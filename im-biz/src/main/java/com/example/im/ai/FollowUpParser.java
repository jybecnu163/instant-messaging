package com.example.im.ai;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析模型输出：分隔符之前是答案，之后是用户可能追问的问题。
 */
public final class FollowUpParser {

    private static final Pattern DELIMITER =
            Pattern.compile("(?i)-{2,}\\s*followups?\\s*-{2,}");
    private static final Pattern LIST_MARKER = Pattern.compile("^\\s*(?:\\d+\\s*[.、)]|[-*•])\\s*");
    private static final int MAX_SUGGESTIONS = 3;
    private static final int MAX_LENGTH = 60;

    private FollowUpParser() {
    }

    public static Result parse(String raw) {
        return parse(raw, question -> false);
    }

    /**
     * @param handoffFilter 用于过滤会触发转人工的候选问题
     */
    public static Result parse(String raw, Predicate<String> handoffFilter) {
        if (raw == null) {
            return new Result("", List.of());
        }
        String text = raw.trim();
        Matcher matcher = DELIMITER.matcher(text);
        if (!matcher.find()) {
            return new Result(text, List.of());
        }
        String answer = text.substring(0, matcher.start()).trim();
        String tail = text.substring(matcher.end());
        List<String> suggestions = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String line : tail.split("\\R")) {
            String question = LIST_MARKER.matcher(line).replaceFirst("").trim();
            if (question.isEmpty()) {
                continue;
            }
            if (question.length() > MAX_LENGTH) {
                question = question.substring(0, MAX_LENGTH);
            }
            if (handoffFilter != null && handoffFilter.test(question)) {
                continue;
            }
            if (!seen.add(question.toLowerCase(Locale.ROOT))) {
                continue;
            }
            suggestions.add(question);
            if (suggestions.size() == MAX_SUGGESTIONS) {
                break;
            }
        }
        return new Result(answer, List.copyOf(suggestions));
    }

    public record Result(String answer, List<String> suggestions) {
    }
}
