package com.example.im.user;

import com.example.im.common.ApiResult;
import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public ApiResult<List<User>> list() {
        return ApiResult.ok(userService.list());
    }

    @GetMapping("/{id}")
    public ApiResult<User> get(@PathVariable("id") long id) {
        User user = userService.findById(id);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return ApiResult.ok(user);
    }
}
