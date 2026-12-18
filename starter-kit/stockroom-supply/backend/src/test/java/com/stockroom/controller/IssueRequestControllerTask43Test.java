package com.stockroom.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockroom.exception.ApiException;
import com.stockroom.exception.GlobalExceptionHandler;
import com.stockroom.model.DeliveryType;
import com.stockroom.model.IssueRequest;
import com.stockroom.model.Material;
import com.stockroom.model.MaterialCategory;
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

@WebMvcTest({IssueRequestController.class, ReportController.class})
@Import(GlobalExceptionHandler.class)
class IssueRequestControllerTask43Test {
  @Autowired
  private MockMvc mockMvc;

  @MockBean
  private IssueRequestService issueRequestService;

  private IssueRequest sampleIssuedRequest() {
    Material m = new Material();
    m.setId(7L);
    m.setName("Chuot khong day");
    m.setCategory(MaterialCategory.IT);
    m.setUnit("cai");
    m.setPackSize(1);
    m.setUnitPrice(250000);
    m.setStockQuantity(19);

    IssueRequest req = new IssueRequest();
    req.setId(401L);
    req.setMaterial(m);
    req.setDepartmentName("Phong IT");
    req.setNeededDate(LocalDate.of(2026, 12, 21));
    req.setQuantity(6);
    req.setUnitPrice(250000);
    req.setBaseAmount(1500000);
    req.setDeliveryType(DeliveryType.DOOR);
    req.setHandlingFee(30000);
    req.setDeliveryFee(0);
    req.setTotalAmount(1530000);
    req.setStatus(RequestStatus.ISSUED);
    req.setIssuedDate(LocalDate.of(2026, 12, 18));
    return req;
  }

  @Test
  void issueRequest_valid_returns200WithIssuedRequestJson() throws Exception {
    when(issueRequestService.issueRequest(401L, "DOOR")).thenReturn(sampleIssuedRequest());

    mockMvc.perform(post("/api/requests/401/issue")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"deliveryType\":\"DOOR\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.request.id").value(401))
        .andExpect(jsonPath("$.request.status").value("ISSUED"))
        .andExpect(jsonPath("$.request.deliveryType").value("DOOR"))
        .andExpect(jsonPath("$.request.handlingFee").value(30000))
        .andExpect(jsonPath("$.request.deliveryFee").value(0))
        .andExpect(jsonPath("$.request.totalAmount").value(1530000))
        .andExpect(jsonPath("$.request.issuedDate").value("2026-12-18"));
  }

  @Test
  void issueRequest_omittedBody_defaultsToPickupAndReturns200() throws Exception {
    IssueRequest pickupIssued = sampleIssuedRequest();
    pickupIssued.setDeliveryType(DeliveryType.PICKUP);
    pickupIssued.setDeliveryFee(0);
    when(issueRequestService.issueRequest(401L, null)).thenReturn(pickupIssued);

    mockMvc.perform(post("/api/requests/401/issue"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.request.id").value(401))
        .andExpect(jsonPath("$.request.status").value("ISSUED"))
        .andExpect(jsonPath("$.request.deliveryType").value("PICKUP"));
  }

  @Test
  void issueRequest_invalidBodyOrDeliveryType_returns400ErrorJson() throws Exception {
    when(issueRequestService.issueRequest(401L, "EXPRESS"))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "deliveryType must be PICKUP or DOOR"));

    mockMvc.perform(post("/api/requests/401/issue")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"deliveryType\":\"EXPRESS\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("deliveryType must be PICKUP or DOOR"));

    mockMvc.perform(post("/api/requests/401/issue")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{invalid-json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Invalid JSON payload"));
  }

  @Test
  void issueRequest_insufficientStockOrWrongStatus_returns409ErrorJson() throws Exception {
    when(issueRequestService.issueRequest(408L, "PICKUP"))
        .thenThrow(new ApiException(HttpStatus.CONFLICT, "Not enough stock to issue this request"));

    mockMvc.perform(post("/api/requests/408/issue")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"deliveryType\":\"PICKUP\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("Not enough stock to issue this request"));
  }

  @Test
  void issueRequest_notFound_returns404ErrorJson() throws Exception {
    when(issueRequestService.issueRequest(999L, "PICKUP"))
        .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Request not found"));

    mockMvc.perform(post("/api/requests/999/issue")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"deliveryType\":\"PICKUP\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("Request not found"));
  }

  @Test
  void getMonthlyReport_validMonth_returns200WithAllCategories() throws Exception {
    when(issueRequestService.getMonthlyReport("2026-11")).thenReturn(Map.of(
        "month", "2026-11",
        "categories", List.of(
            Map.of("category", "OFFICE", "requestCount", 1, "totalQuantity", 24,
                "goodsAmount", 216000, "handlingFee", 10000, "deliveryFee", 0, "totalAmount", 226000),
            Map.of("category", "CLEANING", "requestCount", 0, "totalQuantity", 0,
                "goodsAmount", 0, "handlingFee", 0, "deliveryFee", 0, "totalAmount", 0),
            Map.of("category", "IT", "requestCount", 0, "totalQuantity", 0,
                "goodsAmount", 0, "handlingFee", 0, "deliveryFee", 0, "totalAmount", 0))));

    mockMvc.perform(get("/api/reports/monthly").param("month", "2026-11"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.month").value("2026-11"))
        .andExpect(jsonPath("$.categories.length()").value(3))
        .andExpect(jsonPath("$.categories[0].category").value("OFFICE"))
        .andExpect(jsonPath("$.categories[1].category").value("CLEANING"))
        .andExpect(jsonPath("$.categories[1].totalAmount").value(0))
        .andExpect(jsonPath("$.categories[2].category").value("IT"));
  }

  @Test
  void getMonthlyReport_missingOrInvalidMonth_returns400ErrorJson() throws Exception {
    when(issueRequestService.getMonthlyReport(null))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "month must be a valid YYYY-MM month"));
    when(issueRequestService.getMonthlyReport("2026-99"))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "month is not a valid month"));

    mockMvc.perform(get("/api/reports/monthly"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("month must be a valid YYYY-MM month"));

    mockMvc.perform(get("/api/reports/monthly").param("month", "2026-99"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("month is not a valid month"));
  }
}
