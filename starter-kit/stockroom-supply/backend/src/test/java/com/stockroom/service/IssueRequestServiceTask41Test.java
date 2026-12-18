package com.stockroom.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockroom.dto.CreateIssueRequest;
import com.stockroom.exception.ApiException;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
import com.stockroom.model.RequestStatus;
import com.stockroom.repository.IssueRequestRepository;
import com.stockroom.repository.MaterialRepository;
import com.stockroom.repository.QuantityIncreaseLogRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class IssueRequestServiceTask41Test {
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

  private Material samplePaperMaterial() {
    Material m = new Material();
    m.setId(1L);
    m.setName("Giay A4 Double A");
    m.setCategory(MaterialCategory.OFFICE);
    m.setUnit("ram");
    m.setPackSize(5);
    m.setUnitPrice(72000);
    m.setStockQuantity(150);
    return m;
  }

  private IssueRequest makeRequest(Long id, Material material, LocalDate neededDate, int quantity, RequestStatus status) {
    IssueRequest req = new IssueRequest();
    req.setId(id);
    req.setMaterial(material);
    req.setDepartmentName("Ke toan");
    req.setNeededDate(neededDate);
    req.setQuantity(quantity);
    req.setUnitPrice(material.getUnitPrice());
    req.setBaseAmount(quantity * material.getUnitPrice());
    req.setStatus(status);
    return req;
  }

  @Test
  void createRequest_validPackSize_succeedsWithoutDeductingStock() {
    Material material = samplePaperMaterial();
    when(materialRepository.findById(1L)).thenReturn(Optional.of(material));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    CreateIssueRequest payload = new CreateIssueRequest();
    payload.setMaterialId(1L);
    payload.setDepartmentName("Ke toan");
    payload.setNeededDate("2026-12-24");
    payload.setQuantity(15);

    IssueRequest created = service.createRequest(payload);

    assertThat(created.getStatus()).isEqualTo(RequestStatus.PENDING);
    assertThat(created.getQuantity()).isEqualTo(15);
    assertThat(created.getBaseAmount()).isEqualTo(1080000);
    assertThat(material.getStockQuantity()).isEqualTo(150);
    verify(materialRepository, never()).save(any());
  }

  @Test
  void createRequest_nonPositiveQuantity_throwsBadRequest() {
    Material material = samplePaperMaterial();
    when(materialRepository.findById(1L)).thenReturn(Optional.of(material));

    CreateIssueRequest zeroPayload = new CreateIssueRequest();
    zeroPayload.setMaterialId(1L);
    zeroPayload.setDepartmentName("Ke toan");
    zeroPayload.setNeededDate("2026-12-24");
    zeroPayload.setQuantity(0);

    assertThatThrownBy(() -> service.createRequest(zeroPayload))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

    CreateIssueRequest negativePayload = new CreateIssueRequest();
    negativePayload.setMaterialId(1L);
    negativePayload.setDepartmentName("Ke toan");
    negativePayload.setNeededDate("2026-12-24");
    negativePayload.setQuantity(-5);

    assertThatThrownBy(() -> service.createRequest(negativePayload))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
  }

  @Test
  void createRequest_notMultipleOfPackSize_throwsBadRequest() {
    Material material = samplePaperMaterial();
    when(materialRepository.findById(1L)).thenReturn(Optional.of(material));

    CreateIssueRequest payload = new CreateIssueRequest();
    payload.setMaterialId(1L);
    payload.setDepartmentName("Ke toan");
    payload.setNeededDate("2026-12-24");
    payload.setQuantity(7);

    assertThatThrownBy(() -> service.createRequest(payload))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
          assertThat(apiEx.getMessage()).contains("pack size (5)");
        });
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void listRequests_filterByMonth_matchesYearAndMonthOnNeededDate() {
    Material material = samplePaperMaterial();
    IssueRequest dec2026Pending = makeRequest(1L, material, LocalDate.of(2026, 12, 18), 20, RequestStatus.PENDING);
    IssueRequest dec2026Approved = makeRequest(4L, material, LocalDate.of(2026, 12, 21), 10, RequestStatus.APPROVED);
    IssueRequest jan2027Pending = makeRequest(10L, material, LocalDate.of(2027, 1, 6), 40, RequestStatus.PENDING);
    IssueRequest nov2026Issued = makeRequest(19L, material, LocalDate.of(2026, 11, 27), 20, RequestStatus.ISSUED);
    IssueRequest dec2025Issued = makeRequest(20L, material, LocalDate.of(2025, 12, 10), 50, RequestStatus.ISSUED);

    when(issueRequestRepository.findAllByOrderByIdAsc())
        .thenReturn(List.of(dec2026Pending, dec2026Approved, jan2027Pending, nov2026Issued, dec2025Issued));

    List<IssueRequest> dec2026Only = service.listRequests(null, "2026-12");
    assertThat(dec2026Only).extracting(IssueRequest::getId).containsExactly(1L, 4L);

    List<IssueRequest> pendingOnly = service.listRequests("PENDING", null);
    assertThat(pendingOnly).extracting(IssueRequest::getId).containsExactly(1L, 10L);

    List<IssueRequest> combined = service.listRequests("PENDING", "2026-12");
    assertThat(combined).extracting(IssueRequest::getId).containsExactly(1L);
  }

  @Test
  void listRequests_invalidMonth_throwsBadRequest() {
    for (String badMonth : List.of("2026-13", "2026-00", "2026-1", "abc", "2026/12")) {
      assertThatThrownBy(() -> service.listRequests(null, badMonth))
          .isInstanceOf(ApiException.class)
          .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
  }

  @Test
  void approveRequest_pendingOnToday_succeedsWithoutDeductingStock() {
    Material material = samplePaperMaterial();
    IssueRequest pendingOnToday = makeRequest(1L, material, LocalDate.of(2026, 12, 18), 20, RequestStatus.PENDING);
    when(issueRequestRepository.findById(1L)).thenReturn(Optional.of(pendingOnToday));
    when(issueRequestRepository.save(any(IssueRequest.class))).thenAnswer(inv -> inv.getArgument(0));

    IssueRequest approved = service.approveRequest(1L);

    assertThat(approved.getStatus()).isEqualTo(RequestStatus.APPROVED);
    assertThat(material.getStockQuantity()).isEqualTo(150);
    verify(materialRepository, never()).save(any());
  }

  @Test
  void approveRequest_neededDateBeforeToday_throwsConflict() {
    Material material = samplePaperMaterial();
    IssueRequest overdue = makeRequest(3L, material, LocalDate.of(2026, 12, 17), 10, RequestStatus.PENDING);
    when(issueRequestRepository.findById(3L)).thenReturn(Optional.of(overdue));

    assertThatThrownBy(() -> service.approveRequest(3L))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    assertThat(overdue.getStatus()).isEqualTo(RequestStatus.PENDING);
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void approveRequest_nonPendingStatus_throwsConflict() {
    Material material = samplePaperMaterial();
    for (RequestStatus invalidStatus : List.of(RequestStatus.APPROVED, RequestStatus.REJECTED, RequestStatus.ISSUED)) {
      IssueRequest request = makeRequest(4L, material, LocalDate.of(2026, 12, 21), 10, invalidStatus);
      when(issueRequestRepository.findById(4L)).thenReturn(Optional.of(request));

      assertThatThrownBy(() -> service.approveRequest(4L))
          .isInstanceOf(ApiException.class)
          .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }
    verify(issueRequestRepository, never()).save(any());
  }

  @Test
  void approveRequest_notFound_throwsNotFound() {
    when(issueRequestRepository.findById(9999L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.approveRequest(9999L))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
  }
}
