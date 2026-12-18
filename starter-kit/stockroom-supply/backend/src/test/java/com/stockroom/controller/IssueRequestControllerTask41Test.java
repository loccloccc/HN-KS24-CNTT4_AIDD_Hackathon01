package com.stockroom.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockroom.exception.ApiException;
import com.stockroom.exception.GlobalExceptionHandler;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
import com.stockroom.model.RequestStatus;
import com.stockroom.service.IssueRequestService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(IssueRequestController.class)
@Import(GlobalExceptionHandler.class)
class IssueRequestControllerTask41Test {
  @Autowired
  private MockMvc mockMvc;

  @MockBean
  private IssueRequestService issueRequestService;

  private IssueRequest sampleApprovedRequest() {
    Material m = new Material();
    m.setId(1L);
    m.setName("Giay A4 Double A");
    m.setCategory(MaterialCategory.OFFICE);
    m.setUnit("ram");
    m.setPackSize(5);
    m.setUnitPrice(72000);
    m.setStockQuantity(150);

    IssueRequest req = new IssueRequest();
    req.setId(1L);
    req.setMaterial(m);
    req.setDepartmentName("Ke toan");
    req.setNeededDate(LocalDate.of(2026, 12, 18));
    req.setQuantity(20);
    req.setUnitPrice(72000);
    req.setBaseAmount(1440000);
    req.setStatus(RequestStatus.APPROVED);
    return req;
  }

  @Test
  void listRequests_withStatusAndMonth_returnsRequestsJson() throws Exception {
    when(issueRequestService.listRequests("PENDING", "2026-12"))
        .thenReturn(List.of(sampleApprovedRequest()));

    mockMvc.perform(get("/api/requests").param("status", "PENDING").param("month", "2026-12"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.requests[0].id").value(1));
  }

  @Test
  void listRequests_invalidMonth_returns400ErrorJson() throws Exception {
    when(issueRequestService.listRequests(null, "2026-13"))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "month is not a valid month"));

    mockMvc.perform(get("/api/requests").param("month", "2026-13"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("month is not a valid month"));
  }

  @Test
  void createRequest_invalidPackSize_returns400ErrorJson() throws Exception {
    when(issueRequestService.createRequest(any()))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "quantity must be a multiple of the pack size (5)"));

    mockMvc.perform(post("/api/requests")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"materialId\":1,\"departmentName\":\"Ke toan\",\"neededDate\":\"2026-12-24\",\"quantity\":7}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("quantity must be a multiple of the pack size (5)"));
  }

  @Test
  void approveRequest_success_returns200RequestJson() throws Exception {
    when(issueRequestService.approveRequest(1L)).thenReturn(sampleApprovedRequest());

    mockMvc.perform(post("/api/requests/1/approve"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.request.id").value(1))
        .andExpect(jsonPath("$.request.status").value("APPROVED"));
  }

  @Test
  void approveRequest_overdue_returns409ErrorJson() throws Exception {
    when(issueRequestService.approveRequest(3L))
        .thenThrow(new ApiException(HttpStatus.CONFLICT, "The needed date has passed"));

    mockMvc.perform(post("/api/requests/3/approve"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("The needed date has passed"));
  }

  @Test
  void approveRequest_notFound_returns404ErrorJson() throws Exception {
    when(issueRequestService.approveRequest(9999L))
        .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Request not found"));

    mockMvc.perform(post("/api/requests/9999/approve"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("Request not found"));
  }
}
