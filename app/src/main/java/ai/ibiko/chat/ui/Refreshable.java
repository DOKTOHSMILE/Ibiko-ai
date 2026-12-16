package ai.ibiko.chat.ui;

/**
 * A screen that can be dragged down to refresh: {@link TabBar#attach} puts its list in a drag-to-refresh holder and
 * calls {@link #refresh} when it is pulled. Forms are left out, so nothing typed is lost.
 */
public interface Refreshable {
    /** Redraws the screen from what is saved now. Main thread. */
    void refresh();
}
