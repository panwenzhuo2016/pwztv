package com.fongmi.android.tv.model;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.EpgParser;
import com.fongmi.android.tv.api.LiveParser;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Epg;
import com.fongmi.android.tv.bean.EpgData;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.exception.ExtractException;
import com.fongmi.android.tv.player.Source;
import com.github.catvod.net.OkHttp;
import com.github.catvod.crawler.SpiderDebug;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class LiveViewModel extends ViewModel {

    private enum TaskType {

        LIVE(Constant.TIMEOUT_LIVE),
        EPG(Constant.TIMEOUT_EPG),
        XML(Constant.TIMEOUT_XML),
        URL(Constant.TIMEOUT_PARSE_LIVE);

        final long timeout;

        TaskType(long timeout) {
            this.timeout = timeout;
        }
    }

    private final Map<TaskType, AtomicInteger> taskIds;
    private final List<SimpleDateFormat> formatTime;
    private final Map<TaskType, Future<?>> futures;
    private final SimpleDateFormat formatDate;
    private final ExecutorService executor;

    public final MutableLiveData<Boolean> xml;
    public final MutableLiveData<Result> url;
    public final MutableLiveData<Live> live;
    public final MutableLiveData<Epg> epg;

    public LiveViewModel() {
        this.live = new MutableLiveData<>();
        this.epg = new MutableLiveData<>();
        this.xml = new MutableLiveData<>();
        this.url = new MutableLiveData<>();
        this.formatTime = new ArrayList<>();
        this.futures = new EnumMap<>(TaskType.class);
        this.taskIds = new EnumMap<>(TaskType.class);
        this.executor = Executors.newFixedThreadPool(2);
        this.formatDate = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        this.formatTime.add(new SimpleDateFormat("yyyy-MM-ddHH:mm", Locale.getDefault()));
        this.formatTime.add(new SimpleDateFormat("yyyy-MM-ddHH:mm:ss", Locale.getDefault()));
        for (TaskType type : TaskType.values()) taskIds.put(type, new AtomicInteger(0));
    }

    // 读取直播订阅并记录有效加载结果。
    public void getLive(Live item) {
        // 按任务类型执行并隔离过期请求的结果。
        execute(TaskType.LIVE, () -> {
            // 优先聚合订阅并兼容单一直播配置。
            boolean loading = item.getGroups().isEmpty();
            try {
                LiveParser.start(item.recent());
            } catch (Exception error) {
                // 记录直播订阅加载结果。
                if (loading && !Thread.currentThread().isInterrupted()) SourceRating.record(item, false);
                throw error;
            }
            setTimeZone(item);
            verify(item);
            // 记录直播订阅加载结果。
            if (loading && !Thread.currentThread().isInterrupted()) SourceRating.record(item, !item.getGroups().isEmpty());
            return item;
        });
    }

    public void getXml(Live item) {
        // 按任务类型执行并隔离过期请求的结果。
        execute(TaskType.XML, () -> item.getEpgXml().stream().anyMatch(url -> parseXml(item, url)));
    }

    private boolean parseXml(Live item, String url) {
        try {
            return EpgParser.start(item, url);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public void getEpg(Channel item) {
        String date = formatDate.format(new Date());
        String url = item.getEpg().replace("{date}", date);
        // 按任务类型执行并隔离过期请求的结果。
        execute(TaskType.EPG, () -> {
            if (url.startsWith("http") && !item.getData().equal(date)) item.setData(Epg.objectFrom(OkHttp.string(url), item.getTvgId(), formatTime));
            return item.getData().selected();
        });
    }

    public void getUrl(Channel item) {
        // 按任务类型执行并隔离过期请求的结果。
        execute(TaskType.URL, () -> {
            Source.get().stop();
            // 使用当前线路独立参数生成播放请求。
            Result result = item.result();
            // 解析播放地址并明确拒绝已移除的协议。
            result.setUrl(Source.get().fetch(result));
            return result;
        });
    }

    public void getUrl(Channel item, EpgData data) {
        // 按任务类型执行并隔离过期请求的结果。
        execute(TaskType.URL, () -> {
            Source.get().stop();
            // 使用当前线路独立参数生成播放请求。
            Result result = item.result();
            // 解析播放地址并明确拒绝已移除的协议。
            result.setUrl(item.getCatchup().format(Source.get().fetch(result), data));
            return result;
        });
    }

    // 取消线路解析并使已排队的播放结果失效。
    public void cancelUrl() {
        taskIds.get(TaskType.URL).incrementAndGet();
        Future<?> future = futures.remove(TaskType.URL);
        if (future != null) future.cancel(true);
    }

    // 在主线程再次核验请求后交付播放结果。
    private void postUrl(int requestId, Result result) {
        App.post(() -> {
            if (taskIds.get(TaskType.URL).get() == requestId) url.setValue(result);
        });
    }

    private void setTimeZone(Live live) {
        try {
            TimeZone timeZone = live.getTimeZone().isEmpty() ? TimeZone.getDefault() : TimeZone.getTimeZone(live.getTimeZone());
            formatTime.forEach(simpleDateFormat -> simpleDateFormat.setTimeZone(timeZone));
            formatDate.setTimeZone(timeZone);
        } catch (Exception ignored) {
        }
    }

    private void verify(Live item) {
        item.getGroups().removeIf(Group::isEmpty);
        if (item.getGroups().isEmpty() || item.getGroups().get(0).isKeep()) return;
        item.getGroups().add(0, Group.create(R.string.keep));
        LiveConfig.get().setKeep(item.getGroups());
    }

    // 按任务类型执行并隔离过期请求的结果。
    private <T> void execute(TaskType type, Callable<T> callable) {
        Future<?> oldFuture = futures.get(type);
        AtomicInteger taskId = taskIds.get(type);
        int currentId = taskId.incrementAndGet();
        if (oldFuture != null && !oldFuture.isDone()) oldFuture.cancel(true);
        Future<T> newFuture = App.submit(callable);
        if (executor.isShutdown()) return;
        futures.put(type, newFuture);
        executor.execute(() -> {
            try {
                T result = newFuture.get(type.timeout, TimeUnit.MILLISECONDS);
                if (taskId.get() != currentId) return;
                if (type == TaskType.EPG) epg.postValue((Epg) result);
                else if (type == TaskType.LIVE) live.postValue((Live) result);
                // 在主线程再次核验请求后交付播放结果。
                else if (type == TaskType.URL) postUrl(currentId, (Result) result);
                else if (type == TaskType.XML) xml.postValue((Boolean) result);
            } catch (CancellationException ignored) {
            } catch (Throwable e) {
                if (taskId.get() != currentId) return;
                // 在主线程再次核验请求后交付播放结果。
                if (type == TaskType.URL && e.getCause() instanceof ExtractException) postUrl(currentId, Result.error(e.getCause().getMessage()));
                else if (type == TaskType.LIVE) live.postValue(new Live());
                // 在主线程再次核验请求后交付播放结果。
                else if (type == TaskType.URL) postUrl(currentId, new Result());
                else if (type == TaskType.EPG) epg.postValue(new Epg());
                else if (type == TaskType.XML) xml.postValue(false);
                // 将异常堆栈同时交给本机诊断适配器。
                SpiderDebug.log(e);
            }
        });
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        futures.values().forEach(future -> future.cancel(true));
        if (executor != null) executor.shutdownNow();
    }
}
