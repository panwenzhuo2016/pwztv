package com.fongmi.android.tv.ui.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.BundleCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Setting;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.model.HomeFeed;
import com.fongmi.android.tv.model.ContentFilter;
import com.fongmi.android.tv.ui.adapter.HomeShelfAdapter;
import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.FragmentTypeBinding;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.ui.activity.SearchActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.VodAdapter;
import com.fongmi.android.tv.ui.adapter.HomeHeroAdapter;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.CustomScroller;
import com.fongmi.android.tv.ui.custom.HomeRefresh;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.StringMap;

import java.io.Serializable;
import java.util.HashMap;
import java.util.List;

public class TypeFragment extends BaseFragment implements CustomScroller.Callback, VodAdapter.OnClickListener, SwipeRefreshLayout.OnRefreshListener {

    // 绑定主线程队列与首页刷新操作。
    // 仅页面仍有效时同步首页来源与内容。
    private final HomeRefresh mHomeRefresh = new HomeRefresh(App::post, this::refreshHome);
    private HashMap<String, String> mExtends;
    private FragmentTypeBinding mBinding;
    private CustomScroller mScroller;
    private SiteViewModel mViewModel;
    private VodAdapter mAdapter;
    private HomeShelfAdapter shelves;
    private HomeFeed feed;
    private int historyGeneration;
    private int filteredPages;
    // 为首页推荐卡复用影片点击操作。
    private final HomeHeroAdapter mHero = new HomeHeroAdapter(this);

    public static TypeFragment newInstance(String key, String typeId, Style style, HashMap<String, String> extend, boolean folder, int y) {
        Bundle args = new Bundle();
        args.putInt("y", y);
        args.putString("key", key);
        args.putString("typeId", typeId);
        args.putBoolean("folder", folder);
        args.putParcelable("style", style);
        args.putSerializable("extend", extend);
        TypeFragment fragment = new TypeFragment();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKey() {
        return getArguments().getString("key");
    }

    private String getTypeId() {
        return getArguments().getString("typeId");
    }

    // 兼容各安卓版本安全读取页面样式。
    private Style getStyle() {
        return isFolder() ? Style.list() : getSite().getStyle(BundleCompat.getParcelable(requireArguments(), "style", Style.class));
    }

    // 兼容旧页面参数并校验筛选映射类型。
    private HashMap<String, String> getExtend() {
        // 校验并复制字符串映射，保留空键值兼容性。
        return StringMap.copy(BundleCompat.getSerializable(requireArguments(), "extend", Serializable.class));
    }

    private int getY() {
        return getArguments().getInt("y");
    }

    private boolean isFolder() {
        return getArguments().getBoolean("folder");
    }

    private boolean isHome() {
        return "home".equals(getTypeId());
    }

    private Site getSite() {
        return VodConfig.get().getSite(getKey());
    }

    private FolderFragment getParent() {
        return (FolderFragment) getParentFragment();
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentTypeBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        mBinding.swipeLayout.setColorSchemeResources(R.color.accent);
        mBinding.progressLayout.showProgress();
        mScroller = new CustomScroller(this);
        // 兼容旧页面参数并校验筛选映射类型。
        mExtends = getExtend();
        setRecyclerView();
        setViewModel();
        getVideo();
    }

    @Override
    protected void initEvent() {
        // 首页延后刷新，分类页面保持原有刷新。
        mBinding.swipeLayout.setOnRefreshListener(this);
        mBinding.recycler.addOnScrollListener(mScroller);
    }

    private void setRecyclerView() {
        mBinding.recycler.setTranslationY(-ResUtil.dp2px(getY()));
        mBinding.recycler.setHasFixedSize(true);
        // 配置首页推荐卡及影片列表布局。
        setStyle(getStyle());
    }

    // 配置首页推荐卡及影片列表布局。
    private void setStyle(Style style) {
        if (isHome()) {
            mBinding.recycler.setLayoutManager(new LinearLayoutManager(requireActivity()));
            mBinding.recycler.setItemAnimator(null);
            return;
        }
        mAdapter = new VodAdapter(this, style, Product.getSpec(requireActivity(), style));
        mBinding.recycler.setAdapter(mAdapter);
        if (style.isList()) {
            mBinding.recycler.setLayoutManager(new LinearLayoutManager(requireActivity()));
        } else {
            GridLayoutManager grid = new GridLayoutManager(getContext(), Product.getColumn(requireActivity(), style));
            mBinding.recycler.setLayoutManager(grid);
        }
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        // 刷新影片内容及首页推荐卡。
        mViewModel.result.observe(getViewLifecycleOwner(), this::setAdapter);
        mViewModel.action.observe(getViewLifecycleOwner(), result -> Notify.show(result.getMsg()));
    }

    // 将首页重建移出下拉动画的绘制回调。
    private void getHome() {
        // 当前绘制结束后刷新，同帧重复请求合并。
        mHomeRefresh.request();
    }

    // 仅页面仍有效时同步首页来源与内容。
    private void refreshHome() {
        if (!isAdded() || getView() == null) return;
        RefreshEvent.video();
    }

    private void getVideo() {
        mScroller.reset();
        filteredPages = 0;
        if (isHome()) {
            // 刷新影片内容及首页推荐卡。
            setAdapter(getParent().getResult());
            return;
        }
        mAdapter.clear(() -> {
            if (!mBinding.swipeLayout.isRefreshing()) mBinding.progressLayout.showProgress();
            getVideo(getTypeId(), "1");
        });
    }

    private void getVideo(String typeId, String page) {
        mViewModel.categoryContent(getKey(), typeId, page, true, mExtends);
    }

    // 刷新影片内容及首页推荐卡。
    private void setAdapter(Result result) {
        List<Vod> videos = result.getList();
        boolean first = mScroller.first();
        int size = videos.size();
        // 根据来源结果和过滤状态更新分页。
        mScroller.endLoading(result);
        // 仅在来源明确有下一页时有限跳过过滤空页。
        if (!isHome() && ContentFilter.skipPage(result, !mScroller.isDisable(), filteredPages)) {
            filteredPages++;
            mScroller.setLoading(true);
            getVideo(getTypeId(), String.valueOf(mScroller.addPage()));
            return;
        }
        filteredPages = 0;
        mBinding.progressLayout.showContent(first || !isHome() && mAdapter.getItemCount() == 0, size);
        mBinding.swipeLayout.setRefreshing(false);
        // 将首页内容组织成可独立滚动的片单。
        if (isHome()) showHome(result);
        else if (size > 0) addVideo(result);
    }

    // 将首页内容组织成可独立滚动的片单。
    private void showHome(Result result) {
        // 换源或退出时取消剩余片单。
        if (feed != null) feed.close();
        // 根据首页影片更新推荐卡。
        mHero.show(result.getList());
        VodFragment parent = (VodFragment) getParent().requireParentFragment();
        // 绑定首页横滑片单的导航与加载入口。
        // 从首页片单打开对应的现有分类。
        shelves = new HomeShelfAdapter(requireActivity(), this, parent::openCategory, () -> {
            // 接近末行时只请求下一个分类首页。
            if (feed != null) feed.next();
        });
        // 准备当前来源的全部有效分类。
        // 追加推荐或分类片单并保留已浏览位置。
        feed = new HomeFeed(mViewModel, VodConfig.get().getHome(), result, shelves::append);
        List<Vod> picks = new java.util.ArrayList<>(result.getList());
        // 选取可直接打开的首张精选海报。
        Vod featured = HomeFeed.featured(picks);
        if (featured != null) picks.removeIf(item -> item == featured);
        // 追加推荐或分类片单并保留已浏览位置。
        shelves.append(null, picks);
        mBinding.recycler.setAdapter(new ConcatAdapter(mHero, shelves));
        // 接近末行时只请求下一个分类首页。
        feed.next();
        // 在后台读取当前配置的最近观看。
        if (isResumed()) refreshHistory();
    }

    // 返回首页时同步最新进度。
    @Override public void onResume() {
        super.onResume();
        // 在后台读取当前配置的最近观看。
        if (shelves != null) refreshHistory();
    }

    // 在后台读取当前配置的最近观看。
    private void refreshHistory() {
        int token = ++historyGeneration;
        if (Setting.isIncognito()) {
            // 只更新继续观看并在无记录时移除。
            shelves.history(List.of());
            return;
        }
        int cid = VodConfig.getCid();
        App.execute(() -> {
            List<History> items = History.get(cid);
            App.post(() -> {
                if (historyGeneration != token || shelves == null || cid != VodConfig.getCid()) return;
                // 只更新继续观看并在无记录时移除。
                shelves.history(items.subList(0, Math.min(items.size(), 12)));
            });
        });
    }

    private void addVideo(Result result) {
        // 兼容各安卓版本安全读取页面样式。
        Style style = result.getVod().getStyle(getStyle());
        // 配置首页推荐卡及影片列表布局。
        if (!style.equals(mAdapter.getStyle())) setStyle(style);
        mAdapter.addAll(result.getList(), this::checkMore);
    }

    private void checkMore() {
        if (mScroller.isDisable() || mBinding.recycler.canScrollVertically(1) || mBinding.recycler.getScrollState() != 0 || isHome()) return;
        getVideo(getTypeId(), String.valueOf(mScroller.addPage()));
    }

    public void scrollToTop() {
        mBinding.recycler.smoothScrollToPosition(0);
    }

    public void setFilter(String key, Value value) {
        if (value.isActivated()) mExtends.put(key, value.getV());
        else mExtends.remove(key);
        // 首页延后刷新，分类页面保持原有刷新。
        onRefresh();
    }

    // 首页延后刷新，分类页面保持原有刷新。
    @Override
    public void onRefresh() {
        // 将首页重建移出下拉动画的绘制回调。
        if (isHome()) getHome();
        else getVideo();
    }

    // 销毁页面时取消待执行的首页刷新。
    @Override
    public void onDestroyView() {
        // 页面销毁时使未执行的刷新失效。
        mHomeRefresh.cancel();
        // 换源或退出时取消剩余片单。
        if (feed != null) feed.close();
        feed = null;
        historyGeneration++;
        if (shelves != null) mBinding.recycler.setAdapter(null);
        shelves = null;
        super.onDestroyView();
    }

    @Override
    public void onLoadMore(String page) {
        if (isHome()) return;
        mScroller.setLoading(true);
        getVideo(getTypeId(), page);
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) {
            mViewModel.action(getKey(), item.getAction());
        } else if (item.isFolder()) {
            getParent().openFolder(item.getId(), mExtends);
        } else {
            if (getSite().isIndex()) SearchActivity.start(requireActivity(), item.getName());
            else VideoActivity.start(requireActivity(), getKey(), item.getId(), item.getName(), item.getPic(), isFolder() ? item.getName() : null);
        }
    }

    @Override
    public boolean onLongClick(Vod item) {
        if (item.isAction() || item.isFolder()) return false;
        SearchActivity.start(requireActivity(), item.getName());
        return true;
    }
}
