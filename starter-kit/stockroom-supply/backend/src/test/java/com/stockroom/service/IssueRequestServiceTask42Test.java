package com.stockroom.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockroom.exception.ApiException;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
import com.stockroom.model.QuantityIncreaseLog;
import com.stockroom.model.RequestStatus;
import com.stockroom.repository.IssueRequestRepository;
import com.stockroom.repository.MaterialRepository;
import com.stockroom.repository.QuantityIncreaseLogRepository;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class IssueRequestServiceTask42Test {
  private static final String TODAY = "2026-12-18";

  @Mock
  private IssueRequestRepository issueRequestRepository;

  @Mock
  private MaterialRepository materialRepository;

  @Mock
  private QuantityIncreaseLogRepository quantityIncreaseLogRepository;

  private IssueRequestService service;

  @BeforeEach
  void setUp() {
    service = new IssueRequestService(
        issueRequestRepository, materialRepository, quantityIncreaseLogRepository, TODAY);
  }

  private Material buildMaterial(int packSize, int unitPrice, int stockQuantity) {
    Material m = new Material();
    m.setId(101L);
    m.setName("Test Material");
    m.setCategory(MaterialCategory.CLEANING);
    m.setUnit("cuon");
    m.setPackSize(packSize);
    m.setUnitPrice(unitPrice);
    m.setStockQuantity(stockQuantity);
    return m;
  }

  private IssueRequest buildRequest(
      Long id, Material material, int quantity, RequestStatus status, LocalDate neededDate, int modifyCount) {
    IssueRequest req = new IssueRequest();
    req.setId(id);
    req.setMaterial(material);
    req.setDepartmentName("Hanh chinh");
    req.setNeededDate(neededDate);
    req.setQuantity(quantity);
    req.setUnitPrice(material.getUnitPrice());
    req.setBaseAmount(quantity * material.getUnitPrice());
    req.setAddedAmount(0);
    req.setModifyCount(modifyCount);
    req.setStatus(status);
    return req;
  }

  @Test
  void calculateIncreaseFee_boundaryTiersAndExample50UnitsAt6000() {
    int unitPrice = 6000;
    // +20 units: 20 * 6000 = 120,000
    assertThat(IssueRequestService.calculateIncreaseFee(unitPrice, 20)).isEqualTo(120000);
    // +21 units: 20 * 6000 + 1 * 5400 = 125,400
    assertThat(IssueRequestService.calculateIncreaseFee(unitPrice, 21)).isEqualTo(125400);
    // +40 units: 20 * 6000 + 20 * 5400 = 228,000
    assertThat(IssueRequestService.calculateIncreaseFee(unitPrice, 40)).isEqualTo(228000);
    // +41 units: 20 * 6000 + 20 * 5400 + 1 * 4800 = 232,800
    assertThat(IssueRequestService.calculateIncreaseFee(unitPrice, 41)).isEqualTo(232800);
    // +50 units at 6,000 VND -> 276,000 VND
    assertThat(IssueRequestService.calculateIncreaseFee(unitPrice, 50)).isEqualTo(276000);
    // +60 units: 20 * 6000 + 20 * 5400 + 20 * 4800 = 324,000
    assertThat(IssueRequestService.calculateIncreaseFee(unitPrice, 60)).isEqualTo(324000);
  }

  @Test
  void increaseQuantity_pendingAndApproved_updatesRequestAndSavesLogWithoutDeductingStock() {
    Material material = buildMaterial(10, 6000, 400);
    IssueRequest approvedReq = buildRequest(
        501L, material, 100, RequestStatus.APPROVED, LocalDate.of(2026, 12, 23), 0);
    QuantityIncreaseLog savedLog = new QuantityIncreaseLog();
    savedLog.setId(1L);
    savedLog.setRequestId(501L);
    savedLog.setOldQuantity(100);
    savedLog.setNewQuantity(150);
    savedLog.setAddedQuantity(50);
    savedLog.setFee(276000);
    savedLog.setCreatedAt(LocalDate.of(2026, 12, 18));

    when(issueRequestRepository.findById(501L)).thenReturn(Optional.of(approvedReq));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.save(any(QuantityIncreaseLog.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(501L)).thenReturn(List.of(savedLog));

    Map<String, Object> result = service.increaseQuantity(501L, 150);

    assertThat(result.get("fee")).isEqualTo(276000);
    IssueRequest updated = (IssueRequest) result.get("request");
    assertThat(updated.getQuantity()).isEqualTo(150);
    assertThat(updated.getModifyCount()).isEqualTo(1);
    assertThat(updated.getBaseAmount()).isEqualTo(600000);
    assertThat(updated.getAddedAmount()).isEqualTo(276000);
    assertThat(material.getStockQuantity()).isEqualTo(400);

    ArgumentCaptor<QuantityIncreaseLog> logCaptor = ArgumentCaptor.forClass(QuantityIncreaseLog.class);
    verify(quantityIncreaseLogRepository).save(logCaptor.capture());
    QuantityIncreaseLog captured = logCaptor.getValue();
    assertThat(captured.getRequestId()).isEqualTo(501L);
    assertThat(captured.getOldQuantity()).isEqualTo(100);
    assertThat(captured.getNewQuantity()).isEqualTo(150);
    assertThat(captured.getAddedQuantity()).isEqualTo(50);
    assertThat(captured.getFee()).isEqualTo(276000);
    assertThat(captured.getCreatedAt()).isEqualTo(LocalDate.of(2026, 12, 18));
    verify(materialRepository, never()).save(any());

    IssueRequest pendingReq = buildRequest(
        502L, material, 20, RequestStatus.PENDING, LocalDate.of(2026, 12, 24), 0);
    when(issueRequestRepository.findById(502L)).thenReturn(Optional.of(pendingReq));
    when(quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(502L)).thenReturn(List.of());

    Map<String, Object> pendingResult = service.increaseQuantity(502L, 40);
    assertThat(pendingResult.get("fee")).isEqualTo(120000);
    assertThat(pendingReq.getModifyCount()).isEqualTo(1);
  }

  @Test
  void increaseQuantity_exactStockAllowed_andExceedStockThrowsConflict() {
    Material material = buildMaterial(5, 10000, 100);
    IssueRequest exactStockReq = buildRequest(
        601L, material, 40, RequestStatus.PENDING, LocalDate.of(2026, 12, 25), 0);
    when(issueRequestRepository.findById(601L)).thenReturn(Optional.of(exactStockReq));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.save(any(QuantityIncreaseLog.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(601L)).thenReturn(List.of());

    // +60 -> newQuantity = 100 == stockQuantity 100 (allowed)
    Map<String, Object> result = service.increaseQuantity(601L, 100);
    assertThat(((IssueRequest) result.get("request")).getQuantity()).isEqualTo(100);

    // Next attempt exceeding stock -> 409 Conflict
    IssueRequest overStockReq = buildRequest(
        602L, material, 60, RequestStatus.APPROVED, LocalDate.of(2026, 12, 25), 0);
    when(issueRequestRepository.findById(602L)).thenReturn(Optional.of(overStockReq));

    assertThatThrownBy(() -> service.increaseQuantity(602L, 105))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
  }

  @Test
  void increaseQuantity_maxThreeIncreases_fourthThrowsConflict() {
    Material material = buildMaterial(10, 5000, 500);
    // modifyCount = 2 (3rd increase) -> allowed
    IssueRequest thirdAllowed = buildRequest(
        701L, material, 50, RequestStatus.PENDING, LocalDate.of(2026, 12, 25), 2);
    when(issueRequestRepository.findById(701L)).thenReturn(Optional.of(thirdAllowed));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.save(any(QuantityIncreaseLog.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(701L)).thenReturn(List.of());

    service.increaseQuantity(701L, 60);
    assertThat(thirdAllowed.getModifyCount()).isEqualTo(3);

    // modifyCount = 3 (4th increase) -> 409 Conflict
    assertThatThrownBy(() -> service.increaseQuantity(701L, 70))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    assertThat(thirdAllowed.getModifyCount()).isEqualTo(3);
  }

  @Test
  void increaseQuantity_invalidInputs_throwBadRequest() {
    Material material = buildMaterial(5, 10000, 300);
    IssueRequest req = buildRequest(
        801L, material, 50, RequestStatus.PENDING, LocalDate.of(2026, 12, 25), 0);
    when(issueRequestRepository.findById(801L)).thenReturn(Optional.of(req));

    // null newQuantity
    assertThatThrownBy(() -> service.increaseQuantity(801L, null))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

    // <= oldQuantity
    for (int invalidQty : List.of(50, 40)) {
      assertThatThrownBy(() -> service.increaseQuantity(801L, invalidQty))
          .isInstanceOf(ApiException.class)
          .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    // > +60 added units (+65)
    assertThatThrownBy(() -> service.increaseQuantity(801L, 115))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

    // not multiple of packSize (5)
    assertThatThrownBy(() -> service.increaseQuantity(801L, 53))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

    verify(issueRequestRepository, never()).save(any());
    verify(quantityIncreaseLogRepository, never()).save(any());
  }

  @Test
  void increaseQuantity_invalidStatusOrOverdueOrNotFound_throwsExpectedErrors() {
    Material material = buildMaterial(5, 10000, 300);

    for (RequestStatus disallowed : List.of(RequestStatus.ISSUED, RequestStatus.REJECTED)) {
      IssueRequest req = buildRequest(
          810L, material, 20, disallowed, LocalDate.of(2026, 12, 25), 0);
      when(issueRequestRepository.findById(810L)).thenReturn(Optional.of(req));

      assertThatThrownBy(() -> service.increaseQuantity(810L, 30))
          .isInstanceOf(ApiException.class)
          .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    IssueRequest overdueReq = buildRequest(
        811L, material, 20, RequestStatus.PENDING, LocalDate.of(2026, 12, 17), 0);
    when(issueRequestRepository.findById(811L)).thenReturn(Optional.of(overdueReq));

    assertThatThrownBy(() -> service.increaseQuantity(811L, 30))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

    when(issueRequestRepository.findById(899L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.increaseQuantity(899L, 30))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
  }

  @Test
  void getRequestDetail_returnsRequestAndOrderedHistory_orThrowsNotFound() {
    Material material = buildMaterial(5, 10000, 300);
    IssueRequest req = buildRequest(
        901L, material, 30, RequestStatus.PENDING, LocalDate.of(2026, 12, 25), 1);
    QuantityIncreaseLog log1 = new QuantityIncreaseLog();
    log1.setId(10L);
    log1.setRequestId(901L);
    log1.setOldQuantity(20);
    log1.setNewQuantity(30);
    log1.setAddedQuantity(10);
    log1.setFee(100000);
    log1.setCreatedAt(LocalDate.of(2026, 12, 18));

    when(issueRequestRepository.findById(901L)).thenReturn(Optional.of(req));
    when(quantityIncreaseLogRepository.findByRequestIdOrderByIdAsc(901L)).thenReturn(List.of(log1));

    Map<String, Object> detail = service.getRequestDetail(901L);
    assertThat(detail.get("request")).isSameAs(req);
    assertThat(detail.get("history")).isEqualTo(List.of(log1));

    when(issueRequestRepository.findById(902L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.getRequestDetail(902L))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
  }

  @Test
  void increaseQuantity_whenLogSaveFails_triggersSpringTransactionalRollback() throws NoSuchMethodException {
    Method method = IssueRequestService.class.getMethod("increaseQuantity", Long.class, Integer.class);
    assertThat(method.isAnnotationPresent(Transactional.class)).isTrue();

    Material material = buildMaterial(10, 6000, 400);
    IssueRequest req = buildRequest(
        950L, material, 100, RequestStatus.PENDING, LocalDate.of(2026, 12, 25), 0);
    when(issueRequestRepository.findById(950L)).thenReturn(Optional.of(req));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityIncreaseLogRepository.save(any(QuantityIncreaseLog.class)))
        .thenThrow(new RuntimeException("Simulated DB failure when saving log"));

    PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    TransactionStatus txStatus = new SimpleTransactionStatus();
    when(txManager.getTransaction(any())).thenReturn(txStatus);

    TransactionInterceptor interceptor =
        new TransactionInterceptor(txManager, new AnnotationTransactionAttributeSource());
    ProxyFactory proxyFactory = new ProxyFactory(service);
    proxyFactory.addAdvice(interceptor);
    IssueRequestService transactionalProxy = (IssueRequestService) proxyFactory.getProxy();

    assertThatThrownBy(() -> transactionalProxy.increaseQuantity(950L, 120))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Simulated DB failure");

    verify(txManager).rollback(txStatus);
    verify(txManager, never()).commit(any());
  }
}
