package com.example.co_live.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.R;
import com.example.co_live.model.Chore;

/**
 * Swipe a chore card to the right to finish it. A sage strip with a check grows in behind the
 * card, and the phone ticks once at the point where letting go will count.
 */
public final class ChoreSwipe extends ItemTouchHelper.SimpleCallback {
    private static final float THRESHOLD = 0.35f;

    public interface OnSwiped {
        /** Returns false when the chore wasn't finished, so the card slides back. */
        boolean onSwiped(Chore chore);
    }

    private final ChoreAdapter adapter;
    private final OnSwiped onSwiped;
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Drawable check;
    private final float density;
    private RecyclerView.ViewHolder armed;

    private ChoreSwipe(Context context, ChoreAdapter adapter, OnSwiped onSwiped) {
        super(0, ItemTouchHelper.END);
        this.adapter = adapter;
        this.onSwiped = onSwiped;
        density = context.getResources().getDisplayMetrics().density;
        background.setColor(ContextCompat.getColor(context, R.color.colive_primary));
        label.setColor(ContextCompat.getColor(context, R.color.colive_on_primary));
        label.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15,
                context.getResources().getDisplayMetrics()));
        label.setTypeface(ResourcesCompat.getFont(context, R.font.inter_semibold));
        check = ContextCompat.getDrawable(context, R.drawable.ic_check).mutate();
        check.setTint(label.getColor());
    }

    public static void attach(RecyclerView list, ChoreAdapter adapter, OnSwiped onSwiped) {
        new ItemTouchHelper(new ChoreSwipe(list.getContext(), adapter, onSwiped)).attachToRecyclerView(list);
    }

    @Override
    public int getSwipeDirs(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder holder) {
        return adapter.canComplete(holder.getBindingAdapterPosition()) ? ItemTouchHelper.END : 0;
    }

    @Override
    public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder from,
            @NonNull RecyclerView.ViewHolder to) {
        return false;
    }

    @Override
    public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder holder) {
        return THRESHOLD;
    }

    @Override
    public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
        int position = holder.getBindingAdapterPosition();
        armed = null;
        if (position == RecyclerView.NO_POSITION) return;
        if (onSwiped.onSwiped(adapter.choreAt(position))) Motion.confirm(holder.itemView);
        else adapter.notifyItemChanged(position);
    }

    @Override
    public void onChildDraw(@NonNull Canvas canvas, @NonNull RecyclerView recyclerView,
            @NonNull RecyclerView.ViewHolder holder, float dX, float dY, int actionState, boolean active) {
        android.view.View card = holder.itemView;
        if (dX > 0) {
            float progress = Math.min(1f, dX / (card.getWidth() * THRESHOLD));
            float radius = 20 * density;
            rect.set(card.getLeft(), card.getTop(), card.getRight(), card.getBottom());
            background.setAlpha((int) (255 * Math.min(1f, 0.35f + progress)));
            canvas.drawRoundRect(rect, radius, radius, background);

            int size = (int) (24 * density * (0.8f + 0.2f * progress));
            int left = (int) (card.getLeft() + 20 * density);
            int top = (int) (card.getTop() + (card.getHeight() - size) / 2f);
            check.setAlpha((int) (255 * progress));
            check.setBounds(left, top, left + size, top + size);
            check.draw(canvas);
            label.setAlpha((int) (255 * progress));
            float baseline = card.getTop() + card.getHeight() / 2f - (label.descent() + label.ascent()) / 2f;
            canvas.drawText(recyclerView.getContext().getString(R.string.chore_swipe_done),
                    left + size + 8 * density, baseline, label);

            // One tick when the swipe passes the line, and again if it is pulled back over it.
            boolean past = dX >= card.getWidth() * THRESHOLD;
            if (active && past != (armed == holder)) {
                armed = past ? holder : null;
                Motion.tick(card);
            }
        }
        super.onChildDraw(canvas, recyclerView, holder, dX, dY, actionState, active);
    }

    @Override
    public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder holder) {
        super.clearView(recyclerView, holder);
        if (armed == holder) armed = null;
    }
}
