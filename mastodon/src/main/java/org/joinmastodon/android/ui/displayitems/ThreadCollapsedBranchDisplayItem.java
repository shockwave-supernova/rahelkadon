package org.joinmastodon.android.ui.displayitems;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.TextView;

import org.joinmastodon.android.R;
import org.joinmastodon.android.fragments.BaseStatusListFragment;

public class ThreadCollapsedBranchDisplayItem extends StatusDisplayItem{
	public final String targetStatusID;
	public final int hiddenRepliesCount;
	public final Runnable onExpand;

	public ThreadCollapsedBranchDisplayItem(String targetStatusID, BaseStatusListFragment<?> parentFragment, int hiddenRepliesCount, int threadDepth, Runnable onExpand){
		super("collapsed_"+targetStatusID, parentFragment);
		this.targetStatusID=targetStatusID;
		this.hiddenRepliesCount=hiddenRepliesCount;
		this.threadDepth=threadDepth;
		this.onExpand=onExpand;
	}

	@Override
	public Type getType(){
		return Type.THREAD_COLLAPSED_BRANCH;
	}

	public static class Holder extends StatusDisplayItem.Holder<ThreadCollapsedBranchDisplayItem>{
		private final TextView text;

		public Holder(Context context, ViewGroup parent){
			super(context, R.layout.display_item_thread_collapsed_branch, parent);
			text=findViewById(R.id.text);
			itemView.setOnClickListener(v->onClick());
		}

		@Override
		public void onBind(ThreadCollapsedBranchDisplayItem item){
			text.setText(item.parentFragment.getResources().getQuantityString(R.plurals.ra_show_more_replies, item.hiddenRepliesCount, item.hiddenRepliesCount));
		}

		@Override
		public void onClick(){
			if(item!=null && item.onExpand!=null)
				item.onExpand.run();
		}

		@Override
		public boolean isEnabled(){
			return true;
		}
	}
}
