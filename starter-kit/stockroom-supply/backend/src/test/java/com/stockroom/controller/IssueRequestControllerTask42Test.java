package com.stockroom.controller;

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
import com.stockroom.model.QuantityIncreaseLog;
import com.stockroom.model.RequestStatus;
import com.stockroom.service.IssueRequestService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
class IssueRequestControllerTask42Test {
  @Autowired
  private MockMvc mockMvc;

  @MockBean
  private IssueRequestService issueRequestService;

  private IssueRequest sampleRequest(int quantity, int modifyCount, int addedAmount) {
    Material m = new Material();
    m.setId(201L);
    m.setName("Giay ve sinh cuon");
    m.setCategory(MaterialCategory.CLEANING);
    m.setUnit("cuon");
    m.setPackSize(10);
    m.setUnitPrice(6000);
    m.setStockQuantity(400);

    IssueRequest req = new IssueRequest();
    req.setId(301L);
    req.setMaterial(m);
    req.setDepartmentName("Hanh chinh");
    req.setNeededDate(LocalDate.of(2026, 12, 23));
    req.setQuantity(quantity);
    req.setUnitPrice(6000);
    req.setBaseAmount(600000);
    req.setModifyCount(modifyCount);
    req.setAddedAmount(addedAmount);
    req.setStatus(RequestStatus.APPROVED);
    return req;
  }

  private QuantityIncreaseLog sampleLog() {
    QuantityIncreaseLog log = new QuantityIncreaseLog();
    log.setId(1L);
    log.setRequestId(301L);
    log.setOldQuantity(100);
    log.setNewQuantity(150);
    log.setAddedQuantity(50);
    log.setFee(276000);
    log.setCreatedAt(LocalDate.of(2026, 12, 18));
    return log;
  }

  @Test
  void getRequestDetail_found_returns200WithRequestAndHistory() throws Exception {
    IssueRequest req = sampleRequest(150, 1, 276000);
    QuantityIncreaseLog log = sampleLog();
    when(issueRequestService.getRequestDetail(301L))
        .thenReturn(Map.of("request", req, "history", List.of(log)));

    mockMvc.perform(get("/api/requests/301"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.request.id").value(301))
        .andExpect(jsonPath("$.request.quantity").value(150))
        .andExpect(jsonPath("$.history[0].addedQuantity").value(50))
        .andExpect(jsonPath("$.history[0].fee").value(276000));
  }

  @Test
  void getRequestDetail_notFound_returns404ErrorJson() throws Exception {
    when(issueRequestService.getRequestDetail(999L))
        .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Request not found"));

    mockMvc.perform(get("/api/requests/999"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("Request not found"));
  }

  @Test
  void increaseQuantity_valid_returns200WithRequestFeeAndHistory() throws Exception {
    IssueRequest req = sampleRequest(150, 1, 276000);
    QuantityIncreaseLog log = sampleLog();
    when(issueRequestService.increaseQuantity(301L, 150))
        .thenReturn(Map.of("request", req, "fee", 276000, "history", List.of(log)));

    mockMvc.perform(post("/api/requests/301/increase")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"newQuantity\":150}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.request.quantity").value(150))
        .andExpect(jsonPath("$.fee").value(276000))
        .andExpect(jsonPath("$.history[0].newQuantity").value(150));
  }

  @Test
  void increaseQuantity_missingBodyOrInvalidInput_returns400ErrorJson() throws Exception {
    when(issueRequestService.increaseQuantity(301L, null))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "newQuantity is required"));

    mockMvc.perform(post("/api/requests/301/increase"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("newQuantity is required"));

    mockMvc.perform(post("/api/requests/301/increase")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{bad-json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Invalid JSON payload"));
  }

  @Test
  void increaseQuantity_limitOrStockConflict_returns409ErrorJson() throws Exception {
    when(issueRequestService.increaseQuantity(301L, 160))
        .thenThrow(new ApiException(HttpStatus.CONFLICT, "Maximum increase limit (3) reached"));

    mockMvc.perform(post("/api/requests/301/increase")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"newQuantity\":160}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("Maximum increase limit (3) reached"));
  }

  @Test
  void increaseQuantity_notFound_returns404ErrorJson() throws Exception {
    when(issueRequestService.increaseQuantity(999L, 30))
        .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Request not found"));

    mockMvc.perform(post("/api/requests/999/increase")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"newQuantity\":30}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("Request not found"));
  }
}
