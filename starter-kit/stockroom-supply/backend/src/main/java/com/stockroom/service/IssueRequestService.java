package com.stockroom.service;

import com.stockroom.dto.CreateIssueRequest;
import com.stockroom.exception.ApiException;
import com.stockroom.model.DeliveryType;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
import com.stockroom.model.QuantityIncreaseLog;
import com.stockroom.model.RequestStatus;
import com.stockroom.repository.IssueRequestRepository;
import com.stockroom.repository.MaterialRepository;
import com.stockroom.repository.QuantityIncreaseLogRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IssueRequestService {
  public static final int MAX_INCREASE_COUNT = 3;
  public static final int MAX_ADDED_UNITS = 60;
  public static final int FULL_PRICE_UNITS = 20;
  public static final int SECOND_TIER_LAST_UNIT = 40;
  public static final int MIN_HANDLING_FEE = 10000;
  public static final int HANDLING_ROUND_UNIT = 1000;
  public static final long DOOR_FREE_THRESHOLD = 1500000L;
  public static final int DOOR_DELIVERY_FEE = 30000;

  private final IssueRequestRepository issueRequestRepository;
  private final MaterialRepository materialRepository;
  private final QuantityIncreaseLogRepository quantityIncreaseLogRepository;
  private final String configuredToday;

  @PersistenceContext
  private EntityManager entityManager;

  @Autowired
  public IssueRequestService(
      IssueRequestRepository issueRequestRepository,
      MaterialRepository materialRepository,
      QuantityIncreaseLogRepository quantityIncreaseLogRepository,
      @Value("${stockroom.today:2026-12-18}") String configuredToday) {
    this.issueRequestRepository = issueRequestRepository;
    this.materialRepository = materialRepository;
    this.quantityIncreaseLogRepository = quantityIncreaseLogRepository;
    this.configuredToday = configuredToday;
  }

  IssueRequestService(
      IssueRequestRepository issueRequestRepository,
      MaterialRepository materialRepository,
      QuantityIncreaseLogRepository quantityIncreaseLogRepository,
      EntityManager entityManager,
      String configuredToday) {
    this(issueRequestRepository, materialRepository, quantityIncreaseLogRepository, configuredToday);
    this.entityManager = entityManager;
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  public YearMonth parseStrictMonth(String rawMonth, String fieldName) {
    if (rawMonth == null || !rawMonth.matches("^\\d{4}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM month");
    }
    try {
      return YearMonth.parse(rawMonth);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid month");
    }
  }

  /**
   * Added units 1-20 cost 100% of unitPrice, units 21-40 cost 90%, and units from 41 upward cost 80%.
   */
  public static int calculateIncreaseFee(int unitPrice, int addedUnits) {
    int fullPriceUnits = Math.min(addedUnits, FULL_PRICE_UNITS);
    int secondTierUnits =
        Math.min(Math.max(addedUnits - FULL_PRICE_UNITS, 0), SECOND_TIER_LAST_UNIT - FULL_PRICE_UNITS);
    int thirdTierUnits = Math.max(addedUnits - SECOND_TIER_LAST_UNIT, 0);
    return unitPrice * fullPriceUnits
        + (int) Math.round(unitPrice * 0.9 * secondTierUnits)
        + (int) Math.round(unitPrice * 0.8 * thirdTierUnits);
  }

  /**
   * Handling fee is 2% of goodsAmount floored to 1,000 VND, with a minimum of 10,000 VND.
   */
  public static int calculateHandlingFee(long goodsAmount) {
    if (goodsAmount < 0 || goodsAmount > Long.MAX_VALUE / 2L) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Goods amount is out of supported range");
    }
    long twoPercent = (goodsAmount * 2L) / 100L;
    long floored = (twoPercent / HANDLING_ROUND_UNIT) * HANDLING_ROUND_UNIT;
    long fee = Math.max(MIN_HANDLING_FEE, floored);
    if (fee > Integer.MAX_VALUE) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Handling fee exceeds maximum supported amount");
    }
    return (int) fee;
  }

  public static int calculateDeliveryFee(DeliveryType deliveryType, long goodsAmount) {
    if (deliveryType == DeliveryType.DOOR && goodsAmount < DOOR_FREE_THRESHOLD) {
      return DOOR_DELIVERY_FEE;
    }
    return 0;
  }

  public List<Material> listMaterials() {
    return materialRepository.findAllByOrderByIdAsc();
  }

  public List<IssueRequest> listRequests(String statusFilter, String monthFilter) {
    RequestStatus status = null;
    if (statusFilter != null && !statusFilter.isEmpty()) {
      try {
        status = RequestStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid status filter");
      }
    }
    YearMonth month = null;
    if (monthFilter != null && !monthFilter.isEmpty()) {
      month = parseStrictMonth(monthFilter, "month");
    }

    List<IssueRequest> requests = issueRequestRepository.findAllByOrderByIdAsc();
    if (status != null) {
      final RequestStatus targetStatus = status;
      requests = requests.stream().filter(r -> r.getStatus() == targetStatus).toList();
    }
    if (month != null) {
      final YearMonth targetMonth = month;
      requests = requests.stream()
          .filter(r -> YearMonth.from(r.getNeededDate()).equals(targetMonth))
          .toList();
    }
    return requests;
  }

  private IssueRequest findRequest(Long requestId) {
    return issueRequestRepository.findById(requestId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request not found"));
  }

  public Map<String, Object> getRequestDetail(Long requestId) {
    IssueRequest request = findRequest(requestId);
    List<QuantityIncreaseLog> history = quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(requestId);
    return Map.of("request", request, "history", history);
  }

  public IssueRequest createRequest(CreateIssueRequest payload) {
    if (payload == null || payload.getDepartmentName() == null || payload.getDepartmentName().isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "departmentName is required");
    }
    if (payload.getMaterialId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "materialId is required");
    }
    Material material = materialRepository.findById(payload.getMaterialId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Material not found"));
    LocalDate neededDate = parseStrictDate(payload.getNeededDate(), "neededDate");
    if (neededDate.isBefore(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "neededDate cannot be in the past");
    }
    Integer quantity = payload.getQuantity();
    if (quantity == null || quantity < 1) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "quantity must be a whole number >= 1");
    }
    if (quantity % material.getPackSize() != 0) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "quantity must be a multiple of the pack size (" + material.getPackSize() + ")");
    }
    if (quantity > material.getStockQuantity()) {
      throw new ApiException(HttpStatus.CONFLICT, "Not enough stock for this material");
    }

    IssueRequest request = new IssueRequest();
    request.setMaterial(material);
    request.setDepartmentName(payload.getDepartmentName().trim());
    request.setNeededDate(neededDate);
    request.setQuantity(quantity);
    request.setUnitPrice(material.getUnitPrice());
    request.setBaseAmount(quantity * material.getUnitPrice());
    request.setStatus(RequestStatus.PENDING);
    return issueRequestRepository.save(request);
  }

  @Transactional
  public IssueRequest approveRequest(Long requestId) {
    IssueRequest request = findRequest(requestId);
    if (request.getStatus() != RequestStatus.PENDING) {
      throw new ApiException(HttpStatus.CONFLICT, "Only PENDING requests can be approved");
    }
    if (request.getNeededDate().isBefore(getToday())) {
      throw new ApiException(HttpStatus.CONFLICT, "The needed date has passed");
    }
    request.setStatus(RequestStatus.APPROVED);
    return issueRequestRepository.save(request);
  }

  @Transactional
  public Map<String, Object> increaseQuantity(Long requestId, Integer newQuantity) {
    if (newQuantity == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newQuantity is required");
    }
    IssueRequest request = findRequest(requestId);
    if (request.getStatus() != RequestStatus.PENDING && request.getStatus() != RequestStatus.APPROVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only PENDING or APPROVED requests can be increased");
    }
    int oldQuantity = request.getQuantity();
    if (newQuantity <= oldQuantity) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newQuantity must be greater than the current quantity");
    }
    int addedUnits = newQuantity - oldQuantity;
    if (addedUnits > MAX_ADDED_UNITS) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "One increase adds at most 60 units");
    }
    Material material = request.getMaterial();
    if (newQuantity % material.getPackSize() != 0) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "newQuantity must be a multiple of the pack size (" + material.getPackSize() + ")");
    }
    LocalDate today = getToday();
    if (request.getNeededDate().isBefore(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "The needed date has passed");
    }
    if (request.getModifyCount() >= MAX_INCREASE_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum increase limit (3) reached");
    }
    if (newQuantity > material.getStockQuantity()) {
      throw new ApiException(HttpStatus.CONFLICT, "Not enough stock for the new quantity");
    }

    int fee = calculateIncreaseFee(request.getUnitPrice(), addedUnits);
    request.setQuantity(newQuantity);
    request.setModifyCount(request.getModifyCount() + 1);
    request.setAddedAmount(request.getAddedAmount() + fee);
    IssueRequest saved = issueRequestRepository.save(request);

    QuantityIncreaseLog log = new QuantityIncreaseLog();
    log.setRequestId(requestId);
    log.setOldQuantity(oldQuantity);
    log.setNewQuantity(newQuantity);
    log.setAddedQuantity(addedUnits);
    log.setFee(fee);
    log.setCreatedAt(today);
    quantityIncreaseLogRepository.save(log);

    List<QuantityIncreaseLog> history = quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(requestId);
    return Map.of("request", saved, "fee", fee, "history", history);
  }

  @Transactional
  public IssueRequest issueRequest(Long requestId, String rawDeliveryType) {
    DeliveryType deliveryType;
    if (rawDeliveryType == null || rawDeliveryType.isBlank()) {
      deliveryType = DeliveryType.PICKUP;
    } else {
      try {
        deliveryType = DeliveryType.valueOf(rawDeliveryType.trim());
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "deliveryType must be PICKUP or DOOR");
      }
    }

    IssueRequest request = issueRequestRepository.findByIdForUpdate(requestId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Request not found"));
    if (request.getStatus() != RequestStatus.APPROVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only APPROVED requests can be issued");
    }

    Material material = materialRepository.findByIdForUpdate(request.getMaterial().getId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Material not found"));
    if (entityManager == null) {
      throw new IllegalStateException("EntityManager is required to refresh locked material");
    }
    entityManager.refresh(material, LockModeType.PESSIMISTIC_WRITE);

    if (request.getQuantity() > material.getStockQuantity()) {
      throw new ApiException(HttpStatus.CONFLICT, "Not enough stock to issue this request");
    }

    long goodsAmount = (long) request.getBaseAmount() + request.getAddedAmount();
    if (goodsAmount < 0 || goodsAmount > Integer.MAX_VALUE) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Goods amount exceeds maximum supported amount");
    }
    int handlingFee = calculateHandlingFee(goodsAmount);
    int deliveryFee = calculateDeliveryFee(deliveryType, goodsAmount);
    long totalLong = goodsAmount + handlingFee + deliveryFee;
    if (totalLong > Integer.MAX_VALUE) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Total amount exceeds maximum supported amount");
    }

    material.setStockQuantity(material.getStockQuantity() - request.getQuantity());
    materialRepository.save(material);

    request.setMaterial(material);
    request.setDeliveryType(deliveryType);
    request.setHandlingFee(handlingFee);
    request.setDeliveryFee(deliveryFee);
    request.setTotalAmount((int) totalLong);
    request.setStatus(RequestStatus.ISSUED);
    request.setIssuedDate(getToday());
    return issueRequestRepository.save(request);
  }

  public Map<String, Object> getMonthlyReport(String rawMonth) {
    YearMonth targetMonth = parseStrictMonth(rawMonth, "month");
    LocalDate startDate = targetMonth.atDay(1);
    LocalDate endDate = targetMonth.plusMonths(1).atDay(1);

    List<IssueRequest> issuedRequests =
        issueRequestRepository.findIssuedInDateRange(RequestStatus.ISSUED, startDate, endDate);

    Map<MaterialCategory, CategoryAccumulator> accumulators = new EnumMap<>(MaterialCategory.class);
    for (MaterialCategory category : MaterialCategory.values()) {
      accumulators.put(category, new CategoryAccumulator(category));
    }
    for (IssueRequest request : issuedRequests) {
      accumulators.get(request.getMaterial().getCategory()).add(request);
    }

    List<Map<String, Object>> categories = accumulators.values().stream()
        .map(CategoryAccumulator::toMap)
        .toList();
    return Map.of("month", targetMonth.toString(), "categories", categories);
  }

  private static final class CategoryAccumulator {
    private final MaterialCategory category;
    private long requestCount = 0;
    private long totalQuantity = 0;
    private long goodsAmount = 0;
    private long handlingFee = 0;
    private long deliveryFee = 0;
    private long totalAmount = 0;

    private CategoryAccumulator(MaterialCategory category) {
      this.category = category;
    }

    private void add(IssueRequest request) {
      requestCount += 1;
      totalQuantity += request.getQuantity();
      goodsAmount += (long) request.getBaseAmount() + request.getAddedAmount();
      handlingFee += request.getHandlingFee();
      deliveryFee += request.getDeliveryFee();
      totalAmount += request.getTotalAmount();
    }

    private Map<String, Object> toMap() {
      return Map.of(
          "category", category.name(),
          "requestCount", requestCount,
          "totalQuantity", totalQuantity,
          "goodsAmount", goodsAmount,
          "handlingFee", handlingFee,
          "deliveryFee", deliveryFee,
          "totalAmount", totalAmount);
    }
  }
}
