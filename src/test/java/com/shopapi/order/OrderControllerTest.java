package com.shopapi.order;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.math.BigDecimal;


@WebMvcTest(OrderController.class)
public class OrderControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    @Test
    void getOrderById_existingOrder_returns200AndJsonBody() throws Exception {
        Order order = new Order(
            1,
            1,
            "iPad",
            2,
            new BigDecimal("599.98"),
            "PENDING"
        );

        when(orderService.getOrderById(1)).thenReturn(order);

        mockMvc.perform(get("/api/orders/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.customerId").value(1))
                .andExpect(jsonPath("$.productName").value("iPad"))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalPrice").value(599.98))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void getOrderById_unknownOrder_returns404() throws Exception {
        when(orderService.getOrderById(999)).thenReturn(null);

        mockMvc.perform(get("/api/orders/999"))
                .andExpect(status().isNotFound());
    }
}
