package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Parcelable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapter;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.leanback.widget.OnChildViewHolderSelectedListener;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;
import androidx.viewpager.widget.ViewPager;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Setting;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Collect;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.databinding.ActivityCollectBinding;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.fragment.TvCollectFragment;
import com.fongmi.android.tv.ui.presenter.CollectPresenter;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.List;

public class CollectActivity extends BaseActivity {

    private ActivityCollectBinding mBinding;
    private ArrayObjectAdapter mAdapter;
    private SiteViewModel mViewModel;
    private List<Site> mSites;
    private View mOldView;
    private boolean mSearching;

    public static void start(Activity activity, String keyword) {
        Intent intent = new Intent(activity, CollectActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra("keyword", keyword);
        activity.startActivity(intent);
    }

    // 获取当前电视页面。
    private TvCollectFragment getFragment() {
        return (TvCollectFragment) mBinding.pager.getAdapter().instantiateItem(mBinding.pager, 0);
    }

    private String getKeyword() {
        return getIntent().getStringExtra("keyword");
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityCollectBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        mSearching = false;
        getIntent().putExtras(intent);
        mAdapter.clear();
        setPager();
        search();
    }

    @Override
    protected void initView() {
        setRecyclerView();
        setViewModel();
        saveKeyword();
        setSites();
        setPager();
        search();
    }

    @Override
    protected void initEvent() {
        mBinding.pager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageSelected(int position) {
                mBinding.recycler.setSelectedPosition(position);
            }
        });
        mBinding.recycler.addOnChildViewHolderSelectedListener(new OnChildViewHolderSelectedListener() {
            @Override
            public void onChildViewHolderSelected(@NonNull RecyclerView parent, @Nullable RecyclerView.ViewHolder child, int position, int subposition) {
                onChildSelected(child);
            }
        });
    }

    private void setRecyclerView() {
        mBinding.recycler.setHorizontalSpacing(ResUtil.dp2px(16));
        mBinding.recycler.setRowHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        mBinding.recycler.setAdapter(new ItemBridgeAdapter(mAdapter = new ArrayObjectAdapter(new CollectPresenter())));
    }

    // 接收搜索结果并在完成后按评分排序。
    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.search.observe(this, result -> {
            if (result.getList().isEmpty()) return;
            ((Collect) mAdapter.get(0)).getList().addAll(result.getList());
            // 获取当前电视页面。
            getFragment().addVideo(result.getList());
            mAdapter.add(Collect.create(result.getList()));
            int last = mAdapter.size() - 1;
            // 按当前评分和本轮初始顺序比较来源。
            if (last > 1 && mViewModel.compareSearchPriority(((Collect) mAdapter.get(last - 1)).getSite(), ((Collect) mAdapter.get(last)).getSite()) > 0) {
                // 按评分整理电视搜索来源与全部结果。
                sortResults();
            } else {
                mBinding.pager.getAdapter().notifyDataSetChanged();
            }
        });
        mViewModel.searchRemaining.observe(this, remaining -> {
            if (!mSearching || remaining == null || remaining != 0) return;
            mSearching = false;
            // 按评分整理电视搜索来源与全部结果。
            sortResults();
        });
    }

    // 按评分整理电视搜索来源与全部结果。
    private void sortResults() {
        if (mAdapter.size() < 2) return;
        int selected = Math.max(0, Math.min(mBinding.pager.getCurrentItem(), mAdapter.size() - 1));
        Site selectedSite = ((Collect) mAdapter.get(selected)).getSite();
        List<Collect> groups = new ArrayList<>();
        for (int i = 1; i < mAdapter.size(); i++) groups.add((Collect) mAdapter.get(i));
        // 按当前评分和本轮初始顺序比较来源。
        groups.sort((left, right) -> mViewModel.compareSearchPriority(left.getSite(), right.getSite()));
        Collect all = Collect.all();
        for (Collect group : groups) all.getList().addAll(group.getList());
        mAdapter.clear();
        mAdapter.add(all);
        mAdapter.addAll(1, groups);
        int position = 0;
        for (int i = 1; i < mAdapter.size(); i++) if (((Collect) mAdapter.get(i)).getSite().equals(selectedSite)) position = i;
        setPager();
        mBinding.pager.setCurrentItem(position, false);
        mBinding.recycler.setSelectedPosition(position);
    }

    private void saveKeyword() {
        List<String> items = Setting.getKeyword().isEmpty() ? new ArrayList<>() : App.gson().fromJson(Setting.getKeyword(), new TypeToken<List<String>>() {}.getType());
        items.remove(getKeyword());
        items.add(0, getKeyword());
        if (items.size() > 9) items.remove(9);
        Setting.putKeyword(App.gson().toJson(items));
    }

    private void setSites() {
        mSites = VodConfig.get().getSites().stream().filter(Site::isSearchable).toList();
    }

    private void setPager() {
        mBinding.pager.setAdapter(new PageAdapter(getSupportFragmentManager()));
    }

    // 启动本轮搜索并追踪完成状态。
    private void search() {
        if (mSites.isEmpty()) return;
        mAdapter.add(Collect.all());
        mBinding.pager.getAdapter().notifyDataSetChanged();
        mBinding.result.setText(getString(R.string.collect_result, getKeyword()));
        mSearching = false;
        mViewModel.searchContent(mSites, getKeyword(), false);
        mSearching = true;
    }

    private void onChildSelected(@Nullable RecyclerView.ViewHolder child) {
        if (mOldView != null) mOldView.setActivated(false);
        if (child == null) return;
        mOldView = child.itemView;
        mOldView.setActivated(true);
        App.post(mRunnable, 100);
    }

    private final Runnable mRunnable = new Runnable() {
        @Override
        public void run() {
            mBinding.pager.setCurrentItem(mBinding.recycler.getSelectedPosition());
        }
    };

    @Override
    protected void onBackInvoked() {
        mSearching = false;
        mViewModel.stopSearch();
        super.onBackInvoked();
    }

    class PageAdapter extends FragmentStatePagerAdapter {

        public PageAdapter(@NonNull FragmentManager fm) {
            super(fm);
        }

        @NonNull
        @Override
        // 创建电视分页页面。
        public Fragment getItem(int position) {
            // 创建电视页面片段。
            return TvCollectFragment.newInstance(getKeyword(), (Collect) mAdapter.get(position));
        }

        @Override
        public int getCount() {
            return mAdapter.size();
        }

        @Override
        public void destroyItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
        }

        @Nullable
        @Override
        public Parcelable saveState() {
            return null;
        }

        @Override
        public void restoreState(@Nullable Parcelable state, @Nullable ClassLoader loader) {
        }
    }
}
