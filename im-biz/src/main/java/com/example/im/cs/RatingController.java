package com.example.im.cs;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cs")
public class RatingController {

    private final RatingService ratingService;

    public RatingController(RatingService ratingService) {
        this.ratingService = ratingService;
    }

    @PostMapping("/groups/{groupId}/rating")
    public ApiResult<Void> rate(@PathVariable long groupId,
                                @RequestParam("userId") long userId,
                                @RequestParam("score") int score,
                                @RequestParam(value = "comment", required = false) String comment) {
        AuthContext.assertSameUser(userId);
        ratingService.rate(groupId, userId, score, comment);
        return ApiResult.ok();
    }
}
