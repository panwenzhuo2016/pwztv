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
        mAdapter = new VodAdapter(this, style, Product.getSpec(requireActivity(), style));
        mBinding.recycler.setAdapter(isHome() ? new ConcatAdapter(mHero, mAdapter) : mAdapter);
        if (style.isList()) {
            mBinding.recycler.setLayoutManager(new LinearLayoutManager(requireActivity()));
        } else {
            GridLayoutManager grid = new GridLayoutManager(getContext(), Product.getColumn(requireActivity(), style));
            grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
                // 首页推荐卡占满网格宽度。
                @Override public int getSpanSize(int position) {
                    // 返回可展示的推荐卡数量。
                    return isHome() && mHero.getItemCount() > 0 && position == 0 ? grid.getSpanCount() : 1;
                }
            });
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
        mAdapter.clear(() -> {
            if (!mBinding.swipeLayout.isRefreshing()) mBinding.progressLayout.showProgress();
            // 刷新影片内容及首页推荐卡。
            if (isHome()) setAdapter(getParent().getResult());
            else getVideo(getTypeId(), "1");
        });
    }

    private void getVideo(String typeId, String page) {
        mViewModel.categoryContent(getKey(), typeId, page, true, mExtends);
    }

    // 刷新影片内容及首页推荐卡。
    private void setAdapter(Result result) {
        List<Vod> videos = result.getList();
        // 根据首页影片更新推荐卡。
        if (isHome()) mHero.show(videos);
        boolean first = mScroller.first();
        int size = videos.size();
        mBinding.progressLayout.showContent(first, size);
        mBinding.swipeLayout.setRefreshing(false);
        mScroller.endLoading(result);
        if (size > 0) addVideo(result);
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
