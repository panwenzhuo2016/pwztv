package com.fongmi.android.tv.model;

import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Vod;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class ContentFilter {
    private static final int MAX_FILTERED_PAGE_SKIPS = 3;
    private static final Set<String> EXACT = Set.of("成人", "av", "18+");
    private static final Pattern EXPLICIT = Pattern.compile(
            "色情|情色|擦边|擦邊|三级片|三級片|黄色片|黃色片|"
                    + "成人(?:片|影片|电影|電影|影视|影視|视频|視頻|专区|專區|频道|頻道)|"
                    + "福利(?:片|专区|專區)|无码|無碼|"
                    + "(?:^|[^a-z])(?:porn|porno|pornography|xxx|hentai)(?:$|[^a-z])",
            Pattern.CASE_INSENSITIVE);

    // 统一拦截明确标记的成人及擦边内容。
    private ContentFilter() {}

    // 识别分类和影片字段中的明确成人标记。
    static boolean blocked(String text) {
        if (text == null || text.isBlank()) return false;
        String value = Normalizer.normalize(text, Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT);
        return EXACT.contains(value) || EXPLICIT.matcher(value).find();
    }

    // 仅在来源明确有下一页时有限跳过过滤空页。
    public static boolean skipPage(Result result, boolean hasNext, int skipped) {
        // 判断当前空页是否由内容过滤产生。
        return result.isFilteredOnly() && result.getPageCount() > 0 && hasNext && skipped < MAX_FILTERED_PAGE_SKIPS;
    }

    // 过滤分类及影片并保留原分页信息。
    public static Result apply(Result result) {
        if (result == null) return Result.empty();
        ArrayList<Class> categories = new ArrayList<>();
        for (Class type : result.getTypes()) {
            // 识别分类和影片字段中的明确成人标记。
            if (type != null && !blocked(type.getTypeName())) categories.add(type);
        }
        ArrayList<Vod> videos = new ArrayList<>();
        for (Vod video : result.getList()) {
            if (video == null) continue;
            // 识别分类和影片字段中的明确成人标记。
            if (blocked(video.getTypeName()) || blocked(video.getName()) || blocked(video.getTag()) || blocked(video.getRemarks())) continue;
            videos.add(video);
        }
        // 标记原页有数据但均被内容规则隐藏。
        result.setFilteredOnly(!result.getList().isEmpty() && videos.isEmpty());
        result.setTypes(categories);
        result.setList(videos);
        return result;
    }
}
