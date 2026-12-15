package com.fongmi.android.tv.ui.activity;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.splashscreen.SplashScreen;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.FocusHighlight;
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.OnChildViewHolderSelectedListener;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Setting;
import com.fongmi.android.tv.model.HomeFeed;
import com.fongmi.android.tv.model.HomeUpdateGate;
import com.fongmi.android.tv.ui.presenter.TvHeroPresenter;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.TvUpdater;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Cache;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Func;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.TvActivityHomeBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.CastEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.ServerEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.player.Source;
import com.fongmi.android.tv.player.exo.CacheManager;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.ui.adapter.BaseDiffCallback;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.CustomRowPresenter;
import com.fongmi.android.tv.ui.custom.CustomSelector;
import com.fongmi.android.tv.ui.custom.CustomTitleView;
import com.fongmi.android.tv.ui.dialog.TvSiteDialog;
import com.fongmi.android.tv.ui.presenter.FuncPresenter;
import com.fongmi.android.tv.ui.presenter.HeaderPresenter;
import com.fongmi.android.tv.ui.presenter.HistoryPresenter;
import com.fongmi.android.tv.ui.presenter.ProgressPresenter;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.Clock;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.KeyUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.net.OkHttp;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Optional;

public class TvHomeActivity extends BaseActivity implements CustomTitleView.Listener, VodPresenter.OnClickListener, FuncPresenter.OnClickListener, HistoryPresenter.OnClickListener {

    private TvActivityHomeBinding mBinding;
    private ArrayObjectAdapter mHistoryAdapter;
    private ArrayObjectAdapter mFuncAdapter;
    private ArrayObjectAdapter mAdapter;
    private HistoryPresenter mPresenter;
    private SiteViewModel mViewModel;
    private Result mResult;
    private Clock mClock;
    private HomeFeed feed;
    private int categoryCount;
    private final Map<String, ArrayObjectAdapter> categoryRows = new HashMap<>();
    private final Object loading = new Object();
    private final HomeUpdateGate<Result> homeUpdates = new HomeUpdateGate<>();
    // 焦点离开内容区后显示待更新的首页。
    private final ViewTreeObserver.OnGlobalFocusChangeListener homeFocus = (oldFocus, newFocus) -> {
        // 焦点离开内容区后显示待更新的首页。
        if (newFocus != null) mBinding.getRoot().post(this::applyPendingHome);
    };

    private Site getHome() {
        return VodConfig.get().getHome();
    }

    private Config getConfig() {
        return VodConfig.get().getConfig();
    }

    // 创建页面布局绑定。
    @Override
    protected ViewBinding getBinding() {
        return mBinding = TvActivityHomeBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // 处理电视启动动作。
        checkAction(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
    }

    @Override
    // 初始化电视页面。
    protected void initView() {
        mResult = Result.empty();
        mClock = Clock.create(mBinding.clock);
        mBinding.progressLayout.showProgress();
        // 创建电视更新工具。
        TvUpdater.create().start(this);
        setRecyclerView();
        // 同步自动换源后的标题并显示首页加载结果。
        setViewModel();
        // 固定功能导航并初始化可滚动内容。
        setAdapter();
        initConfig();
        setTitle();
        setLogo();
    }

    @Override
    protected void initEvent() {
        mBinding.title.setListener(this);
        mBinding.getRoot().getViewTreeObserver().addOnGlobalFocusChangeListener(homeFocus);
        mBinding.recycler.addOnChildViewHolderSelectedListener(new OnChildViewHolderSelectedListener() {
            @Override
            public void onChildViewHolderSelected(@NonNull RecyclerView parent, @Nullable RecyclerView.ViewHolder child, int position, int subposition) {
                if (mPresenter.isDelete()) setHistoryDelete(false);
                // 接近末行时只请求下一个分类首页。
                if (feed != null && position >= mAdapter.size() - 2) feed.next();
            }
        });
    }

    // 处理电视启动动作。
    private void checkAction(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            TvVideoActivity.push(this, intent.getStringExtra(Intent.EXTRA_TEXT));
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            // 处理电视文件类型。
            PermissionUtil.requestFile(this, allGranted -> checkType(intent));
        }
    }

    // 处理电视文件类型。
    private void checkType(Intent intent) {
        if ("text/plain".equals(intent.getType()) || UrlUtil.path(intent.getData()).endsWith(".m3u")) {
            loadLive("file:/" + FileChooser.getPathFromUri(intent.getData()));
        } else {
            TvVideoActivity.push(this, intent.getData().toString());
        }
    }

    @SuppressLint("RestrictedApi")
    private void setRecyclerView() {
        CustomSelector selector = new CustomSelector();
        selector.addPresenter(Integer.class, new HeaderPresenter());
        selector.addPresenter(Object.class, new ProgressPresenter());
        selector.addPresenter(String.class, new HeaderPresenter());
        // 复用电视端的点播点击和长按操作。
        selector.addPresenter(TvHeroPresenter.Feature.class, new TvHeroPresenter(this));
        selector.addPresenter(Vod.class, new VodPresenter(this, Style.list()));
        selector.addPresenter(ListRow.class, new CustomRowPresenter(16), VodPresenter.class);
        selector.addPresenter(ListRow.class, new CustomRowPresenter(16, FocusHighlight.ZOOM_FACTOR_SMALL, HorizontalGridView.FOCUS_SCROLL_ALIGNED), HistoryPresenter.class);
        mBinding.recycler.setAdapter(new ItemBridgeAdapter(mAdapter = new ArrayObjectAdapter(selector)));
        mBinding.recycler.setVerticalSpacing(ResUtil.dp2px(16));
    }

    // 同步自动换源后的标题并显示首页加载结果。
    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        // 在浏览时延后同源结果更新。
        mViewModel.result.observe(this, this::onHomeResult);
    }

    // 在浏览时延后同源结果更新。
    private void onHomeResult(Result result) {
        setTitle();
        boolean sameSource = mResult != null && !mResult.getKey().isEmpty() && mResult.getKey().equals(result.getKey());
        // 浏览当前来源时暂存最新首页结果。
        if (homeUpdates.defer(result, sameSource, mBinding.recycler.hasFocus())) return;
        // 更新首页内容与分类筛选缓存。
        applyHome(result);
    }

    // 焦点离开内容区后显示待更新的首页。
    private void applyPendingHome() {
        if (!hasWindowFocus() || mBinding.recycler.hasFocus() || isFinishing() || isDestroyed()) return;
        // 取出并清除待展示的首页结果。
        Result pending = homeUpdates.take();
        // 更新首页内容与分类筛选缓存。
        if (pending != null && pending.getKey().equals(getHome().getKey())) applyHome(pending);
    }

    // 更新首页内容与分类筛选缓存。
    private void applyHome(Result result) {
        if (result.hasMsg()) Notify.show(result.getMsg());
        mAdapter.remove(loading);
        // 换源或退出时取消剩余片单。
        if (feed != null) feed.close();
        int index = getRecommendIndex();
        if (index >= 0 && mAdapter.size() > index) mAdapter.removeItems(index, mAdapter.size() - index);
        // 展示电视精选卡和可横向浏览的推荐。
        addVideo(mResult = result);
        Cache.clear().put(result);
    }

    // 固定功能导航并初始化可滚动内容。
    private void setAdapter() {
        mHistoryAdapter = new ArrayObjectAdapter(mPresenter = new HistoryPresenter(this));
        mFuncAdapter = new ArrayObjectAdapter(new FuncPresenter(this));
        mBinding.functions.setAdapter(new ItemBridgeAdapter(mFuncAdapter));
        mBinding.functions.setHorizontalSpacing(ResUtil.dp2px(16));
        mAdapter.add(R.string.home_recommend);
    }

    private void setTitle() {
        // 在来源名称后显示本机样本评分。
        List<String> items = Arrays.asList(SourceRating.label(getHome()), getConfig().getName(), getString(R.string.app_name));
        Optional<String> optional = items.stream().filter(s -> !TextUtils.isEmpty(s)).findFirst();
        optional.ifPresent(s -> mBinding.title.setText(s));
    }

    private void initConfig() {
        VodConfig.get().init().load(getCallback());
        LiveConfig.get().init().load();
        WallConfig.get().init();
    }

    private Callback getCallback() {
        return new Callback() {
            @Override
            public void success(String result) {
                Notify.show(result);
            }

            @Override
            public void success() {
                showContent();
                getHistory();
                getVideo();
                setLogo();
            }

            @Override
            public void error(String msg) {
                Notify.show(msg);
                showContent();
            }
        };
    }

    private void showContent() {
        mBinding.progressLayout.showContent();
        // 处理电视启动动作。
        checkAction(getIntent());
        // 默认聚焦固定功能栏并保留来源栏入口。
        setFocus();
        setFunc();
    }

    private void loadLive(String url) {
        LiveConfig.load(Config.find(url, 1), new Callback() {
            @Override
            // 处理加载成功回调。
            public void success() {
                // 打开电视直播页面。
                TvLiveActivity.start(getActivity());
            }
        });
    }

    // 默认聚焦固定功能栏并保留来源栏入口。
    private void setFocus() {
        mBinding.title.setSelected(true);
        App.post(() -> mBinding.title.setFocusable(true), 500);
        if (!mBinding.title.hasFocus()) mBinding.functions.requestFocus();
    }

    private void getVideo() {
        // 换源或销毁时丢弃旧结果。
        homeUpdates.clear();
        // 换源或退出时取消剩余片单。
        if (feed != null) feed.close();
        feed = null;
        setTitle();
        mResult = Result.empty();
        int index = getRecommendIndex();
        boolean gone = mAdapter.indexOf(loading) == -1;
        boolean hasItem = gone && mAdapter.size() > index;
        if (hasItem) mAdapter.removeItems(index, mAdapter.size() - index);
        if (gone) mAdapter.add(loading);
        // 首页单源最多等待八秒并自动选择可用来源。
        mViewModel.homeContent();
    }

    // 展示电视精选卡和可横向浏览的推荐。
    private void addVideo(Result result) {
        Style style = result.getStyle(getHome().getStyle());
        List<Vod> items = new ArrayList<>(result.getList());
        // 选取可直接打开的首张精选海报。
        Vod hero = HomeFeed.featured(items);
        if (hero != null) {
            mAdapter.add(new TvHeroPresenter.Feature(hero));
            items.removeIf(item -> item == hero);
        }
        if (style.isList()) mAdapter.addAll(mAdapter.size(), items);
        // 追加可用遥控器横向浏览的片单。
        else addShelf(null, items, style);
        categoryCount = 0;
        categoryRows.clear();
        // 准备当前来源的全部有效分类。
        feed = new HomeFeed(mViewModel, getHome(), result, (type, videos) -> {
            ArrayObjectAdapter existing = categoryRows.get(type.getTypeId());
            if (existing != null) {
                existing.setItems(videos, new BaseDiffCallback<Vod>());
                // 接近末行时只请求下一个分类首页。
                if (feed != null && mBinding.recycler.getSelectedPosition() >= mAdapter.size() - 2) feed.next();
            } else {
                // 追加可用遥控器横向浏览的片单。
                categoryRows.put(type.getTypeId(), addShelf(type.getTypeName(), videos, categoryCount++ % 2 == 0 ? new Style("rect", 1.4f) : Style.rect()));
            }
        });
        // 接近末行时只请求下一个分类首页。
        feed.next();
    }

    // 追加可用遥控器横向浏览的片单。
    private ArrayObjectAdapter addShelf(String title, List<Vod> items, Style style) {
        if (items.isEmpty()) return null;
        if (title != null) mAdapter.add(title);
        ArrayObjectAdapter adapter = new ArrayObjectAdapter(new VodPresenter(this, style));
        adapter.setItems(items, new BaseDiffCallback<Vod>());
        mAdapter.add(new ListRow(adapter));
        return adapter;
    }

    private void setFunc() {
        List<Func> items = new ArrayList<>();
        items.add(Func.create(R.string.home_vod));
        if (LiveConfig.hasUrl()) items.add(Func.create(R.string.home_live));
        items.add(Func.create(R.string.home_search));
        items.add(Func.create(R.string.home_keep));
        items.add(Func.create(R.string.home_push));
        items.add(Func.create(R.string.home_cast));
        items.add(Func.create(R.string.home_setting));
        mFuncAdapter.setItems(items, new BaseDiffCallback<Func>());
    }

    private void getHistory() {
        getHistory(false);
    }

    private void getHistory(boolean renew) {
        List<History> items = Setting.isIncognito() ? List.of() : History.get();
        int header = mAdapter.indexOf(R.string.home_history);
        if (header >= 0 && (items.isEmpty() || renew)) mAdapter.removeItems(header, 2);
        if (renew) mHistoryAdapter = new ArrayObjectAdapter(mPresenter = new HistoryPresenter(this));
        if (!items.isEmpty() && (header < 0 || renew)) {
            int index = mAdapter.indexOf(R.string.home_recommend);
            mAdapter.add(index, R.string.home_history);
            mAdapter.add(index + 1, new ListRow(mHistoryAdapter));
        }
        mHistoryAdapter.setItems(items, new BaseDiffCallback<History>());
    }

    private void setHistoryDelete(boolean delete) {
        mPresenter.setDelete(delete);
        mHistoryAdapter.notifyArrayItemRangeChanged(0, mHistoryAdapter.size());
    }

    private void clearHistory() {
        // 一并移除空历史行及其标题。
        removeHistoryRow();
        History.delete(VodConfig.getCid());
        mPresenter.setDelete(false);
        mHistoryAdapter.clear();
    }

    // 一并移除空历史行及其标题。
    private void removeHistoryRow() {
        int header = mAdapter.indexOf(R.string.home_history);
        if (header >= 0) mAdapter.removeItems(header, 2);
    }

    private int getRecommendIndex() {
        return mAdapter.indexOf(R.string.home_recommend) + 1;
    }

    private void setLogo() {
        ImgUtil.logo(mBinding.logo);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        switch (event.getType()) {
            case SOURCE_PROBE:
                setTitle();
                break;
            case CONFIG:
                setFunc();
                setLogo();
                break;
            case VIDEO:
                getVideo();
                break;
            case HISTORY:
                getHistory();
                break;
            case SIZE:
                getVideo();
                getHistory(true);
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    // 处理电视推送事件。
    public void onServerEvent(ServerEvent event) {
        switch (event.getType()) {
            case SEARCH:
                CollectActivity.start(this, event.getText());
                break;
            case PUSH:
                TvVideoActivity.push(this, event.getText());
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    // 处理电视投屏事件。
    public void onCastEvent(CastEvent event) {
        if (VodConfig.get().getConfig().equals(event.getConfig())) {
            TvVideoActivity.cast(this, event.getHistory().save(VodConfig.getCid()));
        } else {
            VodConfig.load(event.getConfig(), getCallback(event));
        }
    }

    private Callback getCallback(CastEvent event) {
        return new Callback() {
            @Override
            public void success() {
                RefreshEvent.history();
                RefreshEvent.config();
                RefreshEvent.video();
                // 处理电视投屏事件。
                onCastEvent(event);
            }

            @Override
            public void error(String msg) {
                Notify.show(msg);
            }
        };
    }

    @Override
    // 处理电视页面点击。
    public void onItemClick(Func item) {
        switch (item.getResId()) {
            case R.string.home_vod:
                VodActivity.start(this, mResult);
                break;
            case R.string.home_live:
                // 打开电视直播页面。
                TvLiveActivity.start(this);
                break;
            case R.string.home_search:
                // 打开电视搜索页面。
                TvSearchActivity.start(this);
                break;
            case R.string.home_keep:
                // 打开电视收藏页面。
                TvKeepActivity.start(this);
                break;
            case R.string.home_push:
                PushActivity.start(this);
                break;
            case R.string.home_cast:
                // 打开电视投屏页面。
                TvCastActivity.start(this);
                break;
            case R.string.home_setting:
                SettingActivity.start(this);
                break;
        }
    }

    @Override
    // 处理电视页面点击。
    public void onItemClick(Vod item) {
        if (item.isAction()) mViewModel.action(getHome().getKey(), item.getAction());
        else if (getHome().isIndex()) CollectActivity.start(this, item.getName());
        // 打开电视视频播放页面。
        else TvVideoActivity.start(this, getHome().getKey(), item.getId(), item.getName(), item.getPic());
    }

    @Override
    public boolean onLongClick(Vod item) {
        if (item.isAction()) return false;
        CollectActivity.start(this, item.getName());
        return true;
    }

    @Override
    // 处理电视页面点击。
    public void onItemClick(History item) {
        // 打开电视视频播放页面。
        TvVideoActivity.start(this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
    }

    @Override
    public void onItemDelete(History item) {
        mHistoryAdapter.remove(item.delete());
        if (mHistoryAdapter.size() > 0) return;
        // 一并移除空历史行及其标题。
        removeHistoryRow();
        mPresenter.setDelete(false);
    }

    @Override
    public boolean onLongClick() {
        if (mPresenter.isDelete()) clearHistory();
        else setHistoryDelete(true);
        return true;
    }

    @Override
    // 显示电视页面弹窗。
    public void showDialog() {
        // 创建电视端弹窗。
        TvSiteDialog.create(this).show();
    }

    @Override
    public void onRefresh() {
        getVideo();
    }

    @Override
    public void setSite(Site item) {
        VodConfig.get().setHome(item);
        getVideo();
    }

    @Override
    // 保留遥控器菜单及来源栏向下的焦点切换。
    public boolean dispatchKeyEvent(KeyEvent event) {
        // 显示电视页面弹窗。
        if (KeyUtil.isMenuKey(event)) showDialog();
        if (KeyUtil.isActionDown(event) && KeyUtil.isDownKey(event) && getCurrentFocus() == mBinding.title) return mBinding.functions.requestFocus();
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        mClock.start();
        // 焦点离开内容区后显示待更新的首页。
        mBinding.getRoot().post(this::applyPendingHome);
    }

    // 窗口恢复焦点后尝试更新首页。
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // 焦点离开内容区后显示待更新的首页。
        if (hasFocus && mBinding != null) mBinding.getRoot().post(this::applyPendingHome);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mClock.stop();
    }

    @Override
    // 返回时先恢复片单顶部，再沿用退出行为。
    protected void onBackInvoked() {
        if (mBinding.progressLayout.isProgress()) {
            showContent();
        } else if (mPresenter.isDelete()) {
            setHistoryDelete(false);
        } else if (mBinding.recycler.getSelectedPosition() > 0) {
            mBinding.recycler.scrollToPosition(0);
        } else {
            if (PlaybackService.isRunning()) moveTaskToBack(true);
            else super.onBackInvoked();
        }
    }

    @Override
    protected void onDestroy() {
        mBinding.getRoot().getViewTreeObserver().removeOnGlobalFocusChangeListener(homeFocus);
        // 换源或销毁时丢弃旧结果。
        homeUpdates.clear();
        // 换源或退出时取消剩余片单。
        if (feed != null) feed.close();
        CacheManager.get().release();
        LiveConfig.get().clear();
        VodConfig.get().clear();
        AppDatabase.backup();
        OkHttp.get().clear();
        Source.get().exit();
        Server.get().stop();
        super.onDestroy();
    }
}
