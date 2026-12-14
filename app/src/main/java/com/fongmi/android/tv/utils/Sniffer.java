package com.fongmi.android.tv.utils;

import android.net.Uri;
import androidx.collection.LruCache;
import android.text.TextUtils;

import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Rule;
import com.github.catvod.utils.Json;
import com.github.catvod.utils.Util;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Sniffer {

    public static final Pattern CLICKER = Pattern.compile("\\[a=cr:(\\{.*?\\})\\/](.*?)\\[\\/a]");
    public static final Pattern AI_PUSH = Pattern.compile("(https?|thunder|magnet|ed2k|video):\\S+");
    public static final Pattern SNIFFER = Pattern.compile("https?://[^\\s]{12,}\\.(?:m3u8|mp4|mkv|flv|mp3|m4a|aac|mpd)(?:\\?.*)?|https?://.*?video/tos[^\\s]*|rtmp:[^\\s]+");

    public static String getUrl(String text) {
        if (Json.isObj(text) || text.contains("$")) return text;
        Matcher m = AI_PUSH.matcher(text);
        if (m.find()) return m.group(0);
        return text;
    }

    private static final int RULE_LIMIT = 64;
    private static final LruCache<String, Pattern> RULES = new LruCache<>(RULE_LIMIT) {
        // 仅在规则首次参与正则匹配时编译。
        @Override protected Pattern create(String expression) {
            return Pattern.compile(expression);
        }
    };

    // 先匹配全部字面量，再匹配正则。
    static boolean matches(String url, List<String> expressions) {
        for (String expression : expressions) if (url.contains(expression)) return true;
        for (String expression : expressions) if (RULES.get(expression).matcher(url).find()) return true;
        return false;
    }

    // 先应用排除规则再识别视频地址。
    public static boolean isVideoFormat(String url) {
        Rule rule = getRule(UrlUtil.uri(url));
        // 先匹配全部字面量，再匹配正则。
        if (matches(url, rule.getExclude())) return false;
        // 先匹配全部字面量，再匹配正则。
        if (matches(url, rule.getRegex())) return true;
        if (url.contains("url=http") || url.contains("v=http") || url.contains(".html")) return false;
        return SNIFFER.matcher(url).find();
    }

    public static List<String> getScript(Uri uri) {
        return getRule(uri).getScript();
    }

    private static Rule getRule(Uri uri) {
        if (uri.getHost() == null) return Rule.empty();
        String hosts = TextUtils.join(",", Arrays.asList(UrlUtil.host(uri), UrlUtil.host(uri.getQueryParameter("url"))));
        for (Rule rule : VodConfig.get().getRules()) for (String host : rule.getHosts()) if (Util.containOrMatch(hosts, host)) return rule;
        for (Rule rule : LiveConfig.get().getRules()) for (String host : rule.getHosts()) if (Util.containOrMatch(hosts, host)) return rule;
        return Rule.empty();
    }
}
