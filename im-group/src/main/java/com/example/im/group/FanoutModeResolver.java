package com.example.im.group;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class FanoutModeResolver {

    public static final int WRITE_DIFFUSION = 1;
    public static final int READ_DIFFUSION = 2;

    @Value("${im.group.write-diffusion-threshold:200}")
    private int defaultThreshold;

    public boolean useWriteDiffusion(Group group) {
        int threshold = group.getFanoutThreshold() > 0 ? group.getFanoutThreshold() : defaultThreshold;
        return group.getMemberCount() <= threshold;
    }

    public boolean useWriteDiffusion(int memberCount) {
        return memberCount <= defaultThreshold;
    }
}
