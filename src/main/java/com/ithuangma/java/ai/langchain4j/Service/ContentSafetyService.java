package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.Config.ContentSafetyProperties;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.text.BreakIterator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@Slf4j
public class ContentSafetyService {
    public static final String GENERATED_FALLBACK = "这段回复暂时无法展示，请换个话题或稍后重试。";
    private static final String INPUT_REJECTION = "内容包含不适宜的信息，请调整后重试。";
    private static final String SERVICE_UNAVAILABLE = "AI服务暂时不可用，请稍后重试。";

    private final boolean enabled;
    private final List<String> sensitiveWords;
    private final List<String> highRiskWords;

    public ContentSafetyService(ContentSafetyProperties properties) {
        this.enabled = properties.isEnabled();
        this.sensitiveWords = dictionary(properties.getSensitiveWords());
        this.highRiskWords = dictionary(properties.getHighRiskWords());
    }

    public String filter(String content, String scene) {
        return inspect(content, scene, false);
    }

    public String filterGenerated(String content, String scene) {
        return inspect(content, scene, true);
    }

    public Flux<String> filterStream(Flux<String> source, String scene) {
        Objects.requireNonNull(source, "source");
        return Flux.defer(() -> source.collect(StringBuilder::new, StringBuilder::append)
                .flatMapMany(buffer -> Flux.just(filterGenerated(buffer.toString(), scene))))
                .onErrorMap(failure -> new BusinessException(SERVICE_UNAVAILABLE, ErrorCode.SYSTEM_ERROR.getCode(), ""));
    }

    private String inspect(String content, String scene, boolean generated) {
        if (!enabled || content == null || content.isEmpty()) {
            return content;
        }
        NormalizedText normalized = normalize(content);
        boolean[] masked = new boolean[content.length()];
        int highRiskHits = markMatches(normalized, highRiskWords, null);
        int sensitiveHits = markMatches(normalized, sensitiveWords, masked);
        if (highRiskHits > 0 || sensitiveHits > 0) {
            log.warn("scene={} sensitiveHits={} highRiskHits={}", safeScene(scene), sensitiveHits, highRiskHits);
        }
        if (highRiskHits > 0) {
            if (generated) {
                return GENERATED_FALLBACK;
            }
            throw new BusinessException(INPUT_REJECTION, ErrorCode.PARAMS_ERROR.getCode(), "");
        }
        return sensitiveHits == 0 ? content : mask(content, masked);
    }

    private int markMatches(NormalizedText normalized, List<String> words, boolean[] masked) {
        int hits = 0;
        for (String word : words) {
            int searchFrom = 0;
            int matchStart;
            while ((matchStart = normalized.text().indexOf(word, searchFrom)) >= 0) {
                hits++;
                if (masked != null) {
                    int originalStart = normalized.starts()[matchStart];
                    int originalEnd = normalized.ends()[matchStart + word.length() - 1];
                    Arrays.fill(masked, originalStart, originalEnd, true);
                }
                searchFrom = matchStart + 1;
            }
        }
        return hits;
    }

    private String mask(String content, boolean[] masked) {
        StringBuilder filtered = new StringBuilder(content.length());
        int offset = 0;
        while (offset < content.length()) {
            if (!masked[offset]) {
                filtered.append(content.charAt(offset));
                offset++;
                continue;
            }
            int end = offset + 1;
            while (end < content.length() && masked[end]) {
                end++;
            }
            String matched = normalize(content.substring(offset, end)).text();
            filtered.append("*".repeat(Math.max(1, matched.codePointCount(0, matched.length()))));
            offset = end;
        }
        return filtered.toString();
    }

    private List<String> dictionary(List<String> words) {
        if (words == null) {
            return List.of();
        }
        return words.stream().filter(Objects::nonNull).map(String::strip).filter(word -> !word.isEmpty())
                .map(word -> normalize(word).text()).filter(word -> !word.isBlank()).distinct().toList();
    }

    private NormalizedText normalize(String content) {
        StringBuilder visible = new StringBuilder(content.length());
        List<Integer> visibleStarts = new ArrayList<>();
        List<Integer> visibleEnds = new ArrayList<>();
        for (int offset = 0; offset < content.length();) {
            int codePoint = content.codePointAt(offset);
            int end = offset + Character.charCount(codePoint);
            if (!isIgnorable(codePoint)) {
                visible.appendCodePoint(codePoint);
                for (int unit = offset; unit < end; unit++) {
                    visibleStarts.add(offset);
                    visibleEnds.add(end);
                }
            }
            offset = end;
        }
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(visible.toString());
        StringBuilder normalized = new StringBuilder(visible.length());
        List<Integer> starts = new ArrayList<>();
        List<Integer> ends = new ArrayList<>();
        int clusterStart = characters.first();
        for (int clusterEnd = characters.next(); clusterEnd != BreakIterator.DONE; clusterEnd = characters.next()) {
            String cluster = Normalizer.normalize(visible.substring(clusterStart, clusterEnd), Normalizer.Form.NFKC)
                    .toLowerCase(Locale.ROOT);
            for (int offset = 0; offset < cluster.length();) {
                int codePoint = cluster.codePointAt(offset);
                int width = Character.charCount(codePoint);
                if (!isIgnorable(codePoint)) {
                    normalized.appendCodePoint(codePoint);
                    for (int unit = 0; unit < width; unit++) {
                        starts.add(visibleStarts.get(clusterStart));
                        ends.add(visibleEnds.get(clusterEnd - 1));
                    }
                }
                offset += width;
            }
            clusterStart = clusterEnd;
        }
        return new NormalizedText(normalized.toString(), starts.stream().mapToInt(Integer::intValue).toArray(),
                ends.stream().mapToInt(Integer::intValue).toArray());
    }

    private boolean isIgnorable(int codePoint) {
        return Character.getType(codePoint) == Character.FORMAT
                || (Character.isISOControl(codePoint) && codePoint != '\n' && codePoint != '\r' && codePoint != '\t')
                || codePoint == 0x034F || codePoint == 0x115F || codePoint == 0x1160
                || codePoint == 0x17B4 || codePoint == 0x17B5 || codePoint == 0x3164 || codePoint == 0xFFA0
                || (codePoint >= 0x180B && codePoint <= 0x180F)
                || (codePoint >= 0xFE00 && codePoint <= 0xFE0F)
                || (codePoint >= 0xE0100 && codePoint <= 0xE01EF);
    }

    private String safeScene(String scene) {
        return scene != null && scene.matches("[a-z][a-z0-9_.-]{0,63}") ? scene : "unknown";
    }

    private record NormalizedText(String text, int[] starts, int[] ends) {
    }
}
