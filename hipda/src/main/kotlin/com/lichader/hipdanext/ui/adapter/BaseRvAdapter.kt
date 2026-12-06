package com.lichader.hipdanext.ui.adapter;

import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public abstract class BaseRvAdapter<V> extends RecyclerView.Adapter {

    protected RecyclerItemClickListener mItemClickListener;

    private List<V> mDatas = new ArrayList<>();

    public abstract RecyclerView.ViewHolder onCreateViewHolderImpl(ViewGroup parent, int viewType);

    public abstract void onBindViewHolderImpl(RecyclerView.ViewHolder viewHolder, int position);

    @Override
    public int getItemCount() {
        return mDatas.size();
    }

    public void setDatas(List<V> datas) {
        mDatas = datas;
        notifyDataSetChanged();
    }

    public List<V> getDatas() {
        return mDatas;
    }

    public V getItem(int position) {
        if (position < 0 || position >= mDatas.size())
            return null;
        return mDatas.get(position);
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        return onCreateViewHolderImpl(parent, viewType);
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
        onBindViewHolderImpl(holder, position);
        holder.itemView.setTag(position);
        holder.itemView.setOnTouchListener(mItemClickListener);
    }

}
