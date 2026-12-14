package com.fongmi.android.tv.ui.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Collect;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.FragmentCollectBinding;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.ui.activity.FolderActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.CollectAdapter;
import com.fongmi.android.tv.ui.adapter.SearchAdapter;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.CustomScroller;
import com.fongmi.android.tv.utils.ResUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class CollectFragment extends BaseFragment implements MenuProvider, CollectAdapter.OnClickListener, SearchAdapter.OnClickListener, CustomScroller.Callback {

    private FragmentCollectBinding mBinding;
    private CollectAdapter mCollectAdapter;
    private SearchAdapter mSearchAdapter;
    private CustomScroller mScroller;
    private SiteViewModel mViewModel;
    private List<Site> mSites;
    private final Map<Site, Collect> mCollections = new LinkedHashMap<>();
    private Collect mAll;
    private Site mSelectedSite;

    public static CollectFragment newInstance(String keyword) {
        Bundle args = new Bundle();
        args.putString("keyword", keyword);
        CollectFragment fragment = new CollectFragment();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKeyword() {
        return getArguments().getString("keyword");
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentCollectBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void initMenu() {
        if (isHidden()) return;
        AppCompatActivity activity = (AppCompatActivity) requireActivity();
        activity.setSupportActionBar(mBinding.toolbar);
        activity.getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        activity.addMenuProvider(this, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
        activity.setTitle(getKeyword());
    }

    @Override
    protected void initView() {
        EventBus.getDefault().register(this);
        mScroller = new CustomScroller(this);
        setRecyclerView();
        // 监听搜索结果和来源进度。
        setViewModel();
        setSites();
        // 为来源名称和评分计算列表宽度。
        setWidth();
        search();
    }

    @Override
    protected void initEvent() {
        mBinding.toolbar.setOnClickListener(v -> {
            Bundle result = new Bundle();
            result.putBoolean("edit", true);
            getParentFragmentManager().setFragmentResult("result", result);
            getParentFragmentManager().popBackStack();
        });
    }

    private void setRecyclerView() {
        mBinding.collect.setItemAnimator(null);
        mBinding.collect.setHasFixedSize(true);
        mBinding.collect.setAdapter(mCollectAdapter = new CollectAdapter(this));
        mBinding.recycler.setHasFixedSize(true);
        mBinding.recycler.addOnScrollListener(mScroller);
        mBinding.recycler.setAdapter(mSearchAdapter = new SearchAdapter(this));
        ((GridLayoutManager) (mBinding.recycler.getLayoutManager())).setSpanCount(getCount());
    }

    // 监听搜索结果和来源进度。
    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class).init();
        mViewModel.search.observe(this, this::setCollect);
        mViewModel.result.observe(this, this::setSearch);
        // 显示当前仍在搜索的来源数量。
        mViewModel.searchRemaining.observe(getViewLifecycleOwner(), this::showSearchProgress);
        if (!ResUtil.isPad()) {
            mBinding.siteColumn.removeView(mBinding.searchStatus);
            mBinding.siteColumn.addView(mBinding.searchStatus, 0);
        }
    }

    private void setSites() {
        mSites = VodConfig.get().getSites().stream().filter(Site::isSearchable).toList();
    }

    // 为来源名称和评分计算列表宽度。
    private void setWidth() {
        int width = 0;
        int space = ResUtil.dp2px(48);
        int maxWidth = ResUtil.getScreenWidth() / (getCount() + 1) - ResUtil.dp2px(40);
        // 在来源名称后显示本机样本评分。
        for (Site site : mSites) width = Math.max(width, ResUtil.getTextWidth(SourceRating.label(site), 14));
        int contentWidth = width + space;
        int minWidth = ResUtil.dp2px(120);
        int finalWidth = Math.max(minWidth, Math.min(contentWidth, maxWidth));
        ViewGroup.LayoutParams params = mBinding.siteColumn.getLayoutParams();
        params.width = finalWidth;
        mBinding.siteColumn.setLayoutParams(params);
    }

    // 显示当前仍在搜索的来源数量。
    private void showSearchProgress(Integer remaining) {
        boolean searching = remaining != null && remaining > 0;
        mBinding.searchStatus.setVisibility(searching ? View.VISIBLE : View.GONE);
        if (searching) mBinding.searchRemaining.setText(getString(R.string.search_remaining, remaining));
    }

    private void search() {
        if (mSites.isEmpty()) return;
        mCollections.clear();
        mSelectedSite = null;
        mAll = Collect.all();
        mCollectAdapter.setItems(List.of(mAll), () -> mViewModel.searchContent(mSites, getKeyword(), false));
    }

    private int getCount() {
        int count = ResUtil.isLand(requireActivity()) ? 2 : 1;
        if (ResUtil.isPad()) count++;
        return count;
    }

    // 合并搜索结果并按评分刷新来源顺序。
    private void setCollect(Result result) {
        if (result == null || result.getList().isEmpty()) return;
        Site site = result.getVod().getSite();
        Collect group = mCollections.get(site);
        if (group == null) {
            group = new Collect(site, new ArrayList<>());
            mCollections.put(site, group);
        }
        group.getList().addAll(result.getList());
        mAll.getList().addAll(result.getList());
        // 按评分刷新来源和当前选中的影片列表。
        refreshSortedResults();
    }

    // 按评分刷新来源和当前选中的影片列表。
    private void refreshSortedResults() {
        // 按评分降序排列并保留同分来源原顺序。
        List<Site> order = SourceRating.order(mSites);
        List<Collect> groups = new ArrayList<>();
        mAll.setActivated(mSelectedSite == null);
        groups.add(mAll);
        for (Site site : order) {
            Collect group = mCollections.get(site);
            if (group == null) continue;
            group.setActivated(site.equals(mSelectedSite));
            groups.add(group);
        }
        mCollectAdapter.setItems(groups, () -> mCollectAdapter.notifyDataSetChanged());
        List<Vod> videos = new ArrayList<>();
        if (mSelectedSite == null) {
            for (int i = 1; i < groups.size(); i++) videos.addAll(groups.get(i).getList());
        } else if (mCollections.containsKey(mSelectedSite)) {
            videos.addAll(mCollections.get(mSelectedSite).getList());
        }
        mSearchAdapter.setItems(videos, () -> mSearchAdapter.notifyDataSetChanged());
    }

    private void setSearch(Result result) {
        if (result == null) return;
        // 根据来源结果和过滤状态更新分页。
        mScroller.endLoading(result);
        boolean same = !result.getList().isEmpty() && mCollectAdapter.getActivated().getSite().equals(result.getVod().getSite());
        if (same) mCollectAdapter.getActivated().getList().addAll(result.getList());
        if (same) mSearchAdapter.addAll(result.getList());
    }

    @Override
    public void onItemClick(int position, Collect item) {
        mSelectedSite = item == mAll ? null : item.getSite();
        mCollectAdapter.setActivated(position);
        // 按评分刷新来源和当前选中的影片列表。
        refreshSortedResults();
        mBinding.recycler.scrollToPosition(0);
        mScroller.setPage(item.getPage());
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isFolder()) FolderActivity.start(requireActivity(), item.getSiteKey(), Result.folder(item));
        else VideoActivity.collect(requireActivity(), item.getSiteKey(), item.getId(), item.getName(), item.getPic());
    }

    @Override
    public void onLoadMore(String page) {
        Collect activated = mCollectAdapter.getActivated();
        if ("all".equals(activated.getSite().getKey())) return;
        mViewModel.searchContent(activated.getSite(), getKeyword(), false, page);
        activated.setPage(Integer.parseInt(page));
        mScroller.setLoading(true);
    }

    @Override
    public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
    }

    @Override
    public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
        if (menuItem.getItemId() == android.R.id.home) requireActivity().getOnBackPressedDispatcher().onBackPressed();
        return true;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        if (hidden) requireActivity().removeMenuProvider(this);
        else initMenu();
    }

    // 返回搜索结果时刷新来源评分。
    @Override
    public void onResume() {
        super.onResume();
        // 按评分刷新来源和当前选中的影片列表。
        if (mAll != null) refreshSortedResults();
    }

    // 检测完成后刷新搜索来源顺序和状态。
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onProbeRefresh(RefreshEvent event) {
        if (event.getType() != RefreshEvent.Type.SOURCE_PROBE || mAll == null) return;
        // 按评分刷新来源和当前选中的影片列表。
        refreshSortedResults();
    }

    @Override
    public void onDestroyView() {
        EventBus.getDefault().unregister(this);
        super.onDestroyView();
        mViewModel.stopSearch();
        requireActivity().removeMenuProvider(this);
    }
}
