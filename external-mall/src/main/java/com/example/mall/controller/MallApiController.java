package com.example.mall.controller;

import com.example.mall.config.MallProperties;
import com.example.mall.model.MallUser;
import com.example.mall.model.Order;
import com.example.mall.model.Product;
import com.example.mall.service.MallDataService;
import com.example.mall.service.MallTicketService;
import com.example.im.common.ApiResult;
import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 外部商城 REST 接口：登录、商品/订单查询，以及生成 IM 客服入口 URL。
 */
@RestController
@RequestMapping("/api")
public class MallApiController {

    private final MallProperties properties;
    private final MallDataService dataService;
    private final MallTicketService ticketService;

    public MallApiController(MallProperties properties, MallDataService dataService,
                             MallTicketService ticketService) {
        this.properties = properties;
        this.dataService = dataService;
        this.ticketService = ticketService;
    }

    /**
     * 商城登录：演示账号 shopper / 123456，返回会话 token。
     */
    @PostMapping("/login")
    public ApiResult<Map<String, Object>> login(@RequestParam("username") String username,
                                                @RequestParam("password") String password) {
        if (!"shopper".equals(username) || !properties.getPassword().equals(password)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "商城账号或密码错误");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        dataService.saveSession(token, username);
        MallUser user = currentUser(token);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("username", user.getUsername());
        data.put("nickname", user.getNickname());
        return ApiResult.ok(data);
    }

    @GetMapping("/products")
    public ApiResult<Object> products(@RequestParam("token") String token) {
        requireLogin(token);
        return ApiResult.ok(dataService.products());
    }

    @GetMapping("/products/{id}")
    public ApiResult<Product> product(@PathVariable("id") String id,
                                      @RequestParam("token") String token) {
        requireLogin(token);
        return ApiResult.ok(dataService.product(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "商品不存在")));
    }

    @GetMapping("/orders")
    public ApiResult<Object> orders(@RequestParam("token") String token) {
        requireLogin(token);
        return ApiResult.ok(dataService.orders());
    }

    @GetMapping("/orders/{id}")
    public ApiResult<Order> order(@PathVariable("id") String id,
                                  @RequestParam("token") String token) {
        requireLogin(token);
        return ApiResult.ok(dataService.order(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "订单不存在")));
    }

    /**
     * 生成打开 IM 客服会话的 URL：商品走售前，订单走售后。
     */
    @GetMapping("/products/{id}/im-entry")
    public ApiResult<Map<String, Object>> productImEntry(@PathVariable("id") String id,
                                                         @RequestParam("token") String token) {
        requireLogin(token);
        Product product = dataService.product(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "商品不存在"));
        String ticket = ticketService.productTicket(currentUser(token), product);
        return ApiResult.ok(imEntry(ticket));
    }

    @GetMapping("/orders/{id}/im-entry")
    public ApiResult<Map<String, Object>> orderImEntry(@PathVariable("id") String id,
                                                       @RequestParam("token") String token) {
        requireLogin(token);
        Order order = dataService.order(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "订单不存在"));
        String ticket = ticketService.orderTicket(currentUser(token), order);
        return ApiResult.ok(imEntry(ticket));
    }

    private Map<String, Object> imEntry(String ticket) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ticket", ticket);
        data.put("url", properties.getImBaseUrl() + "/?ticket=" + ticket);
        return data;
    }

    private void requireLogin(String token) {
        if (dataService.resolveSession(token) == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录商城");
        }
    }

    private MallUser currentUser(String token) {
        String username = dataService.resolveSession(token);
        if (username == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录商城");
        }
        return new MallUser(username, "商城客户", 9001L);
    }
}
