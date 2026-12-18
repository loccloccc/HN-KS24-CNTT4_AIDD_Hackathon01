package com.stockroom.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockroom.exception.ApiException;
import com.stockroom.model.DeliveryType;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
import com.stockroom.model.RequestStatus;
import com.stockroom.repository.IssueRequestRepository;
import com.stockroom.repository.MaterialRepository;
import com.stockroom.repository.QuantityIncreaseLogRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class IssueRequestServiceTask43Test {
  private static final String TODAY = "2026-12-18";

  @Mock
  private IssueRequestRepository issueRequestRepository;

  @Mock
  private MaterialRepository materialRepository;

  @Mock
  private QuantityIncreaseLogRepository quantityIncreaseLogRepository;

  @Mock
  private EntityManager entityManager;

  private IssueRequestService service;

  @BeforeEach
  void setUp() {
    service = new IssueRequestService(
        issueRequestRepository, materialRepository, quantityIncreaseLogRepository, entityManager, TODAY);
  }

  private Material buildMaterial(Long id, MaterialCategory category, int unitPrice, int stock) {
    Material m = new Material();
    m.setId(id);
    m.setName("Material " + id);
    m.setCategory(category);
    m.setUnit("cai");
    m.setPackSize(1);
    m.setUnitPrice(unitPrice);
    m.setStockQuantity(stock);
    return m;
  }

  private IssueRequest buildApprovedRequest(Long id, Material material, int quantity, int baseAmount, int addedAmount) {
    IssueRequest req = new IssueRequest();
    req.setId(id);
    req.setMaterial(material);
    req.setDepartmentName("Phong IT");
    req.setNeededDate(LocalDate.of(2026, 12, 21));
    req.setQuantity(quantity);
    req.setUnitPrice(material.getUnitPrice());
    req.setBaseAmount(baseAmount);
    req.setAddedAmount(addedAmount);
    req.setStatus(RequestStatus.APPROVED);
    return req;
  }

  @Test
  void calculateHandlingFee_flooredToThousandAndMinimumTenThousand() {
    assertThat(IssueRequestService.calculateHandlingFee(2160000L)).isEqualTo(43000);
    assertThat(IssueRequestService.calculateHandlingFee(1176000L)).isEqualTo(23000);
    assertThat(IssueRequestService.calculateHandlingFee(832000L)).isEqualTo(16000);
    assertThat(IssueRequestService.calculateHandlingFee(1499999L)).isEqualTo(29000);
    assertThat(IssueRequestService.calculateHandlingFee(1500000L)).isEqualTo(30000);
    assertThat(IssueRequestService.calculateHandlingFee(500000L)).isEqualTo(10000);
    assertThat(IssueRequestService.calculateHandlingFee(200000L)).isEqualTo(10000);
    assertThat(IssueRequestService.calculateHandlingFee(0L)).isEqualTo(10000);
  }

  @Test
  void repositories_usePessimisticWriteLockOnIssueRequestAndMaterial() throws NoSuchMethodException {
    Method reqMethod = IssueRequestRepository.class.getMethod("findByIdForUpdate", Long.class);
    Lock reqLock = reqMethod.getAnnotation(Lock.class);
    assertThat(reqLock).isNotNull();
    assertThat(reqLock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

    Method matMethod = MaterialRepository.class.getMethod("findByIdForUpdate", Long.class);
    Lock matLock = matMethod.getAnnotation(Lock.class);
    assertThat(matLock).isNotNull();
    assertThat(matLock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

    var primaryCtor = IssueRequestService.class.getConstructor(
        IssueRequestRepository.class,
        MaterialRepository.class,
        QuantityIncreaseLogRepository.class,
        String.class);
    assertThat(primaryCtor.isAnnotationPresent(Autowired.class)).isTrue();
  }

  @Test
  void issueRequest_locksRequestThenMaterialThenRefreshes_andNeverUsesNonLockingFindById() {
    Material paper = buildMaterial(10L, MaterialCategory.OFFICE, 72000, 150);
    IssueRequest reqFloored = buildApprovedRequest(100L, paper, 30, 2160000, 0);

    when(issueRequestRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(reqFloored));
    when(materialRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(paper));
    when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    IssueRequest issued = service.issueRequest(100L, "PICKUP");

    assertThat(issued.getStatus()).isEqualTo(RequestStatus.ISSUED);
    assertThat(issued.getDeliveryType()).isEqualTo(DeliveryType.PICKUP);
    assertThat(issued.getHandlingFee()).isEqualTo(43000);
    assertThat(issued.getDeliveryFee()).isEqualTo(0);
    assertThat(issued.getTotalAmount()).isEqualTo(2203000);
    assertThat(issued.getIssuedDate()).isEqualTo(LocalDate.of(2026, 12, 18));
    assertThat(paper.getStockQuantity()).isEqualTo(120);

    InOrder order = inOrder(issueRequestRepository, materialRepository, entityManager);
    order.verify(issueRequestRepository).findByIdForUpdate(100L);
    order.verify(materialRepository).findByIdForUpdate(10L);
    order.verify(entityManager).refresh(paper, LockModeType.PESSIMISTIC_WRITE);

    verify(issueRequestRepository, never()).findById(anyLong());
    verify(materialRepository, never()).findById(anyLong());

    Material pen = buildMaterial(11L, MaterialCategory.OFFICE, 4000, 300);
    IssueRequest reqMinFee = buildApprovedRequest(101L, pen, 50, 200000, 0);

    when(issueRequestRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(reqMinFee));
    when(materialRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(pen));

    IssueRequest issuedMin = service.issueRequest(101L, "PICKUP");
    assertThat(issuedMin.getHandlingFee()).isEqualTo(10000);
    assertThat(issuedMin.getDeliveryFee()).isEqualTo(0);
    assertThat(issuedMin.getTotalAmount()).isEqualTo(210000);
    assertThat(pen.getStockQuantity()).isEqualTo(250);
  }

  @Test
  void issueRequest_doorBoundariesAt1499999And1500000() {
    Material customMat = buildMaterial(20L, MaterialCategory.IT, 1499999, 10);
    IssueRequest justBelowThreshold = buildApprovedRequest(200L, customMat, 1, 1499999, 0);

    when(issueRequestRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(justBelowThreshold));
    when(materialRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(customMat));
    when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    IssueRequest belowIssued = service.issueRequest(200L, "DOOR");
    assertThat(belowIssued.getHandlingFee()).isEqualTo(29000);
    assertThat(belowIssued.getDeliveryFee()).isEqualTo(30000);
    assertThat(belowIssued.getTotalAmount()).isEqualTo(1558999);
    assertThat(customMat.getStockQuantity()).isEqualTo(9);

    Material mouse = buildMaterial(21L, MaterialCategory.IT, 250000, 25);
    IssueRequest exactThreshold = buildApprovedRequest(201L, mouse, 6, 1500000, 0);

    when(issueRequestRepository.findByIdForUpdate(201L)).thenReturn(Optional.of(exactThreshold));
    when(materialRepository.findByIdForUpdate(21L)).thenReturn(Optional.of(mouse));

    IssueRequest exactIssued = service.issueRequest(201L, "DOOR");
    assertThat(exactIssued.getHandlingFee()).isEqualTo(30000);
    assertThat(exactIssued.getDeliveryFee()).isEqualTo(0);
    assertThat(exactIssued.getTotalAmount()).isEqualTo(1530000);
    assertThat(mouse.getStockQuantity()).isEqualTo(19);
  }

  @Test
  void issueRequest_doorUsesSumOfBaseAndAddedAmountForFreeThreshold() {
    Material mat = buildMaterial(22L, MaterialCategory.CLEANING, 100000, 30);
    IssueRequest req = buildApprovedRequest(202L, mat, 16, 900000, 600000);

    when(issueRequestRepository.findByIdForUpdate(202L)).thenReturn(Optional.of(req));
    when(materialRepository.findByIdForUpdate(22L)).thenReturn(Optional.of(mat));
    when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    IssueRequest issued = service.issueRequest(202L, "DOOR");
    assertThat(issued.getHandlingFee()).isEqualTo(30000);
    assertThat(issued.getDeliveryFee()).isEqualTo(0);
    assertThat(issued.getTotalAmount()).isEqualTo(1530000);
  }

  @Test
  void issueRequest_insufficientStock_returnsConflictWithoutPartialDeductionAndKeepsApproved() {
    Material gloves = buildMaterial(30L, MaterialCategory.CLEANING, 18000, 30);
    IssueRequest req = buildApprovedRequest(300L, gloves, 40, 720000, 0);

    when(issueRequestRepository.findByIdForUpdate(300L)).thenReturn(Optional.of(req));
    when(materialRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(gloves));

    assertThatThrownBy(() -> service.issueRequest(300L, "PICKUP"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

    assertThat(gloves.getStockQuantity()).isEqualTo(30);
    assertThat(req.getStatus()).isEqualTo(RequestStatus.APPROVED);
    assertThat(req.getIssuedDate()).isNull();
    assertThat(req.getTotalAmount()).isEqualTo(0);
    verify(materialRepository, never()).save(any());
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void issueRequest_omittedOrBlankDeliveryType_defaultsToPickup() {
    Material mat = buildMaterial(12L, MaterialCategory.OFFICE, 72000, 100);
    for (String omittedType : new String[] {null, "", "   "}) {
      mat.setStockQuantity(100);
      IssueRequest req = buildApprovedRequest(102L, mat, 10, 720000, 0);
      when(issueRequestRepository.findByIdForUpdate(102L)).thenReturn(Optional.of(req));
      when(materialRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(mat));
      when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));
      when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

      IssueRequest issued = service.issueRequest(102L, omittedType);
      assertThat(issued.getStatus()).isEqualTo(RequestStatus.ISSUED);
      assertThat(issued.getDeliveryType()).isEqualTo(DeliveryType.PICKUP);
      assertThat(issued.getHandlingFee()).isEqualTo(14000);
      assertThat(issued.getDeliveryFee()).isEqualTo(0);
      assertThat(issued.getTotalAmount()).isEqualTo(734000);
      assertThat(mat.getStockQuantity()).isEqualTo(90);
    }
  }

  @Test
  void issueRequest_invalidDeliveryTypeOrStatusOrMissingIds_throwsExpectedErrors() {
    for (String badType : new String[] {"EXPRESS", "door"}) {
      assertThatThrownBy(() -> service.issueRequest(400L, badType))
          .isInstanceOf(ApiException.class)
          .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    Material mat = buildMaterial(40L, MaterialCategory.OFFICE, 10000, 100);
    for (RequestStatus invalidStatus : List.of(RequestStatus.PENDING, RequestStatus.ISSUED, RequestStatus.REJECTED)) {
      IssueRequest req = buildApprovedRequest(401L, mat, 10, 100000, 0);
      req.setStatus(invalidStatus);
      when(issueRequestRepository.findByIdForUpdate(401L)).thenReturn(Optional.of(req));

      assertThatThrownBy(() -> service.issueRequest(401L, "PICKUP"))
          .isInstanceOf(ApiException.class)
          .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    when(issueRequestRepository.findByIdForUpdate(404L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.issueRequest(404L, "PICKUP"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));

    // Lock query returns empty -> 404 without fallback to findById
    IssueRequest approvedMissingMat = buildApprovedRequest(405L, mat, 10, 100000, 0);
    when(issueRequestRepository.findByIdForUpdate(405L)).thenReturn(Optional.of(approvedMissingMat));
    when(materialRepository.findByIdForUpdate(40L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.issueRequest(405L, "PICKUP"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    verify(materialRepository, never()).findById(anyLong());
  }

  @Test
  void issueRequest_amountExceedingIntMax_returnsBadRequestInsteadOfOverflow500() {
    Material mat = buildMaterial(50L, MaterialCategory.IT, 1000000, 100);
    IssueRequest hugeReq = buildApprovedRequest(500L, mat, 1, Integer.MAX_VALUE - 5000, 0);

    when(issueRequestRepository.findByIdForUpdate(500L)).thenReturn(Optional.of(hugeReq));
    when(materialRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(mat));

    assertThatThrownBy(() -> service.issueRequest(500L, "PICKUP"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

    assertThat(mat.getStockQuantity()).isEqualTo(100);
    assertThat(hugeReq.getStatus()).isEqualTo(RequestStatus.APPROVED);
    verify(materialRepository, never()).save(any());
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void issueRequest_whenSaveFails_triggersSpringTransactionalRollback() throws NoSuchMethodException {
    Method method = IssueRequestService.class.getMethod("issueRequest", Long.class, String.class);
    assertThat(method.isAnnotationPresent(Transactional.class)).isTrue();

    Material mat = buildMaterial(60L, MaterialCategory.OFFICE, 72000, 100);
    IssueRequest req = buildApprovedRequest(600L, mat, 20, 1440000, 0);

    when(issueRequestRepository.findByIdForUpdate(600L)).thenReturn(Optional.of(req));
    when(materialRepository.findByIdForUpdate(60L)).thenReturn(Optional.of(mat));
    when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));
    when(issueRequestRepository.save(any(IssueRequest.class)))
        .thenThrow(new RuntimeException("Simulated DB failure saving IssueRequest"));

    PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    TransactionStatus txStatus = new SimpleTransactionStatus();
    when(txManager.getTransaction(any())).thenReturn(txStatus);

    TransactionInterceptor interceptor =
        new TransactionInterceptor(txManager, new AnnotationTransactionAttributeSource());
    ProxyFactory proxyFactory = new ProxyFactory(service);
    proxyFactory.addAdvice(interceptor);
    IssueRequestService transactionalProxy = (IssueRequestService) proxyFactory.getProxy();

    assertThatThrownBy(() -> transactionalProxy.issueRequest(600L, "PICKUP"))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Simulated DB failure");

    verify(txManager).rollback(txStatus);
    verify(txManager, never()).commit(any());
  }

  @Test
  void issueRequest_concurrentSameRequest_onlyOneSucceedsAndSecondReceives409Conflict() throws Exception {
    ConcurrentTransactionalHarness harness = new ConcurrentTransactionalHarness();
    Material mat = harness.putCommittedMaterial(buildMaterial(80L, MaterialCategory.OFFICE, 72000, 50));
    harness.putCommittedRequest(buildApprovedRequest(800L, mat, 20, 1440000, 0));

    // Pause thread 1 right after acquiring the IssueRequest lock and saving Material so thread 2 genuinely waits on lock
    CountDownLatch thread1HoldingLock = new CountDownLatch(1);
    CountDownLatch allowThread1ToCommit = new CountDownLatch(1);
    AtomicInteger saveCalls = new AtomicInteger(0);
    harness.onMaterialSaveHook = () -> {
      if (saveCalls.incrementAndGet() == 1) {
        thread1HoldingLock.countDown();
        try {
          allowThread1ToCommit.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
    };

    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Future<IssueRequest> f1 = pool.submit(() -> harness.proxy.issueRequest(800L, "PICKUP"));
      assertThat(thread1HoldingLock.await(5, TimeUnit.SECONDS)).isTrue();

      Future<Throwable> f2 = pool.submit(() -> {
        try {
          harness.proxy.issueRequest(800L, "PICKUP");
          return null;
        } catch (Throwable t) {
          return t;
        }
      });

      // Give thread 2 a moment to block on IssueRequest row lock before thread 1 commits
      Thread.sleep(100);
      allowThread1ToCommit.countDown();

      IssueRequest issued = f1.get(5, TimeUnit.SECONDS);
      Throwable secondError = f2.get(5, TimeUnit.SECONDS);

      assertThat(issued.getStatus()).isEqualTo(RequestStatus.ISSUED);
      assertThat(secondError).isInstanceOf(ApiException.class);
      assertThat(((ApiException) secondError).getStatus()).isEqualTo(HttpStatus.CONFLICT);

      assertThat(harness.committedMaterials.get(80L).getStockQuantity()).isEqualTo(30);
      assertThat(harness.committedRequests.get(800L).getStatus()).isEqualTo(RequestStatus.ISSUED);
      assertThat(saveCalls.get()).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void issueRequest_concurrentDifferentRequestsSameMaterial_refreshesStaleL1CacheAndSecondReceives409() throws Exception {
    ConcurrentTransactionalHarness harness = new ConcurrentTransactionalHarness();
    Material mat = harness.putCommittedMaterial(buildMaterial(90L, MaterialCategory.CLEANING, 18000, 30));
    harness.putCommittedRequest(buildApprovedRequest(901L, mat, 20, 360000, 0));
    harness.putCommittedRequest(buildApprovedRequest(902L, mat, 20, 360000, 0));

    // Thread 1 locks req 901 + material 90, deducts 30 -> 10, then pauses BEFORE commit.
    // While Thread 1 holds the material lock, Thread 2 locks req 902 (loading stale stock=30 via EAGER into L1 cache)
    // and then blocks on material 90's lock until Thread 1 commits.
    CountDownLatch thread1LockedMaterialAndSaved = new CountDownLatch(1);
    CountDownLatch thread2PreloadedStaleL1AndAboutToLockMaterial = new CountDownLatch(1);
    AtomicInteger matSaveCount = new AtomicInteger(0);
    harness.onMaterialSaveHook = () -> {
      if (matSaveCount.incrementAndGet() == 1) {
        thread1LockedMaterialAndSaved.countDown();
        try {
          thread2PreloadedStaleL1AndAboutToLockMaterial.await(5, TimeUnit.SECONDS);
          Thread.sleep(100);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
    };
    harness.onBeforeMaterialLockHook = reqId -> {
      if (reqId.equals(902L)) {
        thread2PreloadedStaleL1AndAboutToLockMaterial.countDown();
      }
    };

    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Future<IssueRequest> f1 = pool.submit(() -> harness.proxy.issueRequest(901L, "PICKUP"));
      assertThat(thread1LockedMaterialAndSaved.await(5, TimeUnit.SECONDS)).isTrue();

      Future<Throwable> f2 = pool.submit(() -> {
        try {
          harness.proxy.issueRequest(902L, "PICKUP");
          return null;
        } catch (Throwable t) {
          return t;
        }
      });

      IssueRequest firstIssued = f1.get(5, TimeUnit.SECONDS);
      Throwable secondError = f2.get(5, TimeUnit.SECONDS);

      assertThat(firstIssued.getStatus()).isEqualTo(RequestStatus.ISSUED);
      assertThat(secondError).isInstanceOf(ApiException.class);
      assertThat(((ApiException) secondError).getStatus()).isEqualTo(HttpStatus.CONFLICT);

      assertThat(harness.committedMaterials.get(90L).getStockQuantity()).isEqualTo(10);
      assertThat(harness.committedRequests.get(901L).getStatus()).isEqualTo(RequestStatus.ISSUED);
      assertThat(harness.committedRequests.get(902L).getStatus()).isEqualTo(RequestStatus.APPROVED);
      assertThat(matSaveCount.get()).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void getMonthlyReport_queriesIssuedDateRangeAndAlwaysReturnsAllThreeCategoriesWithLongTotals() {
    Material officeMat = buildMaterial(70L, MaterialCategory.OFFICE, 1000000, 100);
    Material itMat = buildMaterial(71L, MaterialCategory.IT, 1000000, 100);

    IssueRequest r1 = buildApprovedRequest(700L, officeMat, 2, 1500000000, 0);
    r1.setStatus(RequestStatus.ISSUED);
    r1.setHandlingFee(30000000);
    r1.setDeliveryFee(0);
    r1.setTotalAmount(1530000000);
    r1.setIssuedDate(LocalDate.of(2026, 11, 27));

    IssueRequest r2 = buildApprovedRequest(701L, itMat, 3, 1200000000, 0);
    r2.setStatus(RequestStatus.ISSUED);
    r2.setHandlingFee(24000000);
    r2.setDeliveryFee(0);
    r2.setTotalAmount(1224000000);
    r2.setIssuedDate(LocalDate.of(2026, 11, 30));

    when(issueRequestRepository.findIssuedInDateRange(
        RequestStatus.ISSUED, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)))
        .thenReturn(List.of(r1, r2));

    Map<String, Object> report = service.getMonthlyReport("2026-11");
    assertThat(report.get("month")).isEqualTo("2026-11");

    @SuppressWarnings("unchecked")
    List<Map<String, Object>> categories = (List<Map<String, Object>>) report.get("categories");
    assertThat(categories).hasSize(3);
    assertThat(categories.get(0)).containsEntry("category", "OFFICE")
        .containsEntry("requestCount", 1L)
        .containsEntry("totalQuantity", 2L)
        .containsEntry("goodsAmount", 1500000000L)
        .containsEntry("handlingFee", 30000000L)
        .containsEntry("deliveryFee", 0L)
        .containsEntry("totalAmount", 1530000000L);
    assertThat(categories.get(1)).containsEntry("category", "CLEANING")
        .containsEntry("requestCount", 0L)
        .containsEntry("totalQuantity", 0L)
        .containsEntry("goodsAmount", 0L)
        .containsEntry("handlingFee", 0L)
        .containsEntry("deliveryFee", 0L)
        .containsEntry("totalAmount", 0L);
    assertThat(categories.get(2)).containsEntry("category", "IT")
        .containsEntry("requestCount", 1L)
        .containsEntry("totalQuantity", 3L)
        .containsEntry("totalAmount", 1224000000L);
  }

  @Test
  void getMonthlyReport_invalidOrMissingMonth_throwsBadRequest() {
    for (String badMonth : new String[] {null, "", "2026-13", "2026-00", "2026-1", "abc"}) {
      assertThatThrownBy(() -> service.getMonthlyReport(badMonth))
          .isInstanceOf(ApiException.class)
          .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
  }

  /**
   * Simulates two isolated Spring/Hibernate transactions with row-level PESSIMISTIC_WRITE locks,
   * Hibernate L1 cache (preserving stale EAGER-loaded entities until EntityManager.refresh),
   * and atomic commit/rollback semantics.
   */
  private static final class ConcurrentTransactionalHarness {
    final Map<Long, Material> committedMaterials = new ConcurrentHashMap<>();
    final Map<Long, IssueRequest> committedRequests = new ConcurrentHashMap<>();
    final Map<Long, ReentrantLock> materialLocks = new ConcurrentHashMap<>();
    final Map<Long, ReentrantLock> requestLocks = new ConcurrentHashMap<>();

    final ThreadLocal<TxContext> currentTx = new ThreadLocal<>();
    volatile Runnable onMaterialSaveHook = () -> {};
    volatile java.util.function.Consumer<Long> onBeforeMaterialLockHook = id -> {};

    final IssueRequestService proxy;

    private static final class TxContext extends SimpleTransactionStatus {
      final List<ReentrantLock> heldLocks = new ArrayList<>();
      final Map<Long, Material> l1Materials = new ConcurrentHashMap<>();
      final Map<Long, IssueRequest> l1Requests = new ConcurrentHashMap<>();
      final Map<Long, Material> pendingMaterials = new ConcurrentHashMap<>();
      final Map<Long, IssueRequest> pendingRequests = new ConcurrentHashMap<>();
      Long activeRequestId;
    }

    ConcurrentTransactionalHarness() {
      IssueRequestRepository reqRepo = mock(IssueRequestRepository.class);
      MaterialRepository matRepo = mock(MaterialRepository.class);
      QuantityIncreaseLogRepository logRepo = mock(QuantityIncreaseLogRepository.class);
      EntityManager em = mock(EntityManager.class);

      when(reqRepo.findByIdForUpdate(anyLong())).thenAnswer(inv -> {
        Long id = inv.getArgument(0);
        TxContext tx = requireTx();
        lockRow(requestLocks, id, tx);
        tx.activeRequestId = id;
        IssueRequest committed = committedRequests.get(id);
        if (committed == null) {
          return Optional.empty();
        }
        // Hibernate FetchType.EAGER caches the Material snapshot at request load time in L1 cache
        IssueRequest managedReq = tx.l1Requests.computeIfAbsent(id, k -> copyRequest(committed, tx));
        onBeforeMaterialLockHook.accept(id);
        return Optional.of(managedReq);
      });

      when(matRepo.findByIdForUpdate(anyLong())).thenAnswer(inv -> {
        Long id = inv.getArgument(0);
        TxContext tx = requireTx();
        lockRow(materialLocks, id, tx);
        Material committed = committedMaterials.get(id);
        if (committed == null) {
          return Optional.empty();
        }
        // Hibernate L1 cache keeps the previously EAGER-loaded instance until EntityManager.refresh is called
        Material managedMat = tx.l1Materials.computeIfAbsent(id, k -> copyMaterial(committed));
        return Optional.of(managedMat);
      });

      doAnswer(inv -> {
        Material managedMat = inv.getArgument(0);
        LockModeType lockMode = inv.getArgument(1);
        TxContext tx = requireTx();
        if (lockMode == LockModeType.PESSIMISTIC_WRITE) {
          lockRow(materialLocks, managedMat.getId(), tx);
        }
        Material fresh = committedMaterials.get(managedMat.getId());
        if (fresh != null) {
          managedMat.setStockQuantity(fresh.getStockQuantity());
          managedMat.setUnitPrice(fresh.getUnitPrice());
          managedMat.setPackSize(fresh.getPackSize());
          managedMat.setName(fresh.getName());
          managedMat.setCategory(fresh.getCategory());
          managedMat.setUnit(fresh.getUnit());
        }
        return null;
      }).when(em).refresh(any(Material.class), any(LockModeType.class));

      when(matRepo.save(any(Material.class))).thenAnswer(inv -> {
        Material m = inv.getArgument(0);
        TxContext tx = requireTx();
        tx.pendingMaterials.put(m.getId(), copyMaterial(m));
        onMaterialSaveHook.run();
        return m;
      });

      when(reqRepo.save(any(IssueRequest.class))).thenAnswer(inv -> {
        IssueRequest r = inv.getArgument(0);
        TxContext tx = requireTx();
        tx.pendingRequests.put(r.getId(), copyRequest(r, null));
        return r;
      });

      PlatformTransactionManager txManager = new PlatformTransactionManager() {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
          TxContext tx = new TxContext();
          currentTx.set(tx);
          return tx;
        }

        @Override
        public void commit(TransactionStatus status) {
          TxContext tx = (TxContext) status;
          try {
            committedMaterials.putAll(tx.pendingMaterials);
            committedRequests.putAll(tx.pendingRequests);
          } finally {
            releaseLocks(tx);
            currentTx.remove();
          }
        }

        @Override
        public void rollback(TransactionStatus status) {
          TxContext tx = (TxContext) status;
          try {
            tx.pendingMaterials.clear();
            tx.pendingRequests.clear();
          } finally {
            releaseLocks(tx);
            currentTx.remove();
          }
        }
      };

      IssueRequestService target = new IssueRequestService(reqRepo, matRepo, logRepo, em, TODAY);
      TransactionInterceptor interceptor =
          new TransactionInterceptor(txManager, new AnnotationTransactionAttributeSource());
      ProxyFactory pf = new ProxyFactory(target);
      pf.addAdvice(interceptor);
      this.proxy = (IssueRequestService) pf.getProxy();
    }

    Material putCommittedMaterial(Material m) {
      Material copy = copyMaterial(m);
      committedMaterials.put(copy.getId(), copy);
      return copy;
    }

    IssueRequest putCommittedRequest(IssueRequest r) {
      IssueRequest copy = copyRequest(r, null);
      committedRequests.put(copy.getId(), copy);
      return copy;
    }

    private TxContext requireTx() {
      TxContext tx = currentTx.get();
      if (tx == null) {
        throw new IllegalStateException("No active transaction");
      }
      return tx;
    }

    private void lockRow(Map<Long, ReentrantLock> locks, Long id, TxContext tx) {
      ReentrantLock lock = locks.computeIfAbsent(id, k -> new ReentrantLock());
      if (!lock.isHeldByCurrentThread()) {
        lock.lock();
        tx.heldLocks.add(lock);
      }
    }

    private void releaseLocks(TxContext tx) {
      for (int i = tx.heldLocks.size() - 1; i >= 0; i--) {
        ReentrantLock lock = tx.heldLocks.get(i);
        if (lock.isHeldByCurrentThread()) {
          lock.unlock();
        }
      }
    }

    private Material copyMaterial(Material src) {
      Material copy = new Material();
      copy.setId(src.getId());
      copy.setName(src.getName());
      copy.setCategory(src.getCategory());
      copy.setUnit(src.getUnit());
      copy.setPackSize(src.getPackSize());
      copy.setUnitPrice(src.getUnitPrice());
      copy.setStockQuantity(src.getStockQuantity());
      return copy;
    }

    private IssueRequest copyRequest(IssueRequest src, TxContext tx) {
      IssueRequest copy = new IssueRequest();
      copy.setId(src.getId());
      Material matSnapshot = committedMaterials.getOrDefault(src.getMaterial().getId(), src.getMaterial());
      Material matRef = tx != null
          ? tx.l1Materials.computeIfAbsent(matSnapshot.getId(), k -> copyMaterial(matSnapshot))
          : copyMaterial(matSnapshot);
      copy.setMaterial(matRef);
      copy.setDepartmentName(src.getDepartmentName());
      copy.setNeededDate(src.getNeededDate());
      copy.setQuantity(src.getQuantity());
      copy.setUnitPrice(src.getUnitPrice());
      copy.setBaseAmount(src.getBaseAmount());
      copy.setStatus(src.getStatus());
      copy.setModifyCount(src.getModifyCount());
      copy.setAddedAmount(src.getAddedAmount());
      copy.setDeliveryType(src.getDeliveryType());
      copy.setHandlingFee(src.getHandlingFee());
      copy.setDeliveryFee(src.getDeliveryFee());
      copy.setTotalAmount(src.getTotalAmount());
      copy.setIssuedDate(src.getIssuedDate());
      return copy;
    }
  }
}
