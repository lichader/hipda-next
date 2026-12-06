package com.lichader.hipdanext.ui.adapter

import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

abstract class BaseRvAdapter<V> : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    protected var mItemClickListener: RecyclerItemClickListener? = null

    var datas: List<V> = ArrayList()
        set(value) {
            val removed = field.size
            field = value
            // The list is replaced as a whole: the old rows go, the new ones come.
            notifyItemRangeRemoved(0, removed)
            notifyItemRangeInserted(0, value.size)
        }

    abstract fun onCreateViewHolderImpl(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder

    abstract fun onBindViewHolderImpl(viewHolder: RecyclerView.ViewHolder, position: Int)

    override fun getItemCount(): Int = datas.size

    fun getItem(position: Int): V? {
        if (position < 0 || position >= datas.size) return null
        return datas[position]
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        onCreateViewHolderImpl(parent, viewType)

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        onBindViewHolderImpl(holder, position)
        holder.itemView.tag = position
        holder.itemView.setOnTouchListener(mItemClickListener)
    }
}
