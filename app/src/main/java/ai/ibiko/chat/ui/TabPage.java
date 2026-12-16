package ai.ibiko.chat.ui;

import android.content.ContextWrapper;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.Window;

/**
 * One tab's page inside {@link TabsActivity}: the screen's own code, run with the host as its context. It keeps the
 * calls the screen made as an Activity (onCreate, setContentView, onResume, finish, runOnUiThread …) so a screen
 * moved into the pager reads the same, but nothing here starts or closes an Activity of its own.
 */
abstract class TabPage extends ContextWrapper {
    final TabsActivity host;
    final String tab;
    View view;

    TabPage(TabsActivity host, String tab) {
        super(host);
        this.host = host;
        this.tab = tab;
    }

    /** Builds the page; it hands its view to {@link #setContentView}. */
    protected void onCreate(Bundle saved) {
    }

    protected void setContentView(View v) {
        view = v;
    }

    /** The page's frame from its XML layout; the cards that change with the data are added to it in code. */
    protected View inflate(int layout) {
        return android.view.LayoutInflater.from(this).inflate(layout, null, false);
    }

    /** The page is shown (the host resumed, or its tab was picked): redraw what may have changed. */
    protected void onResume() {
    }

    protected void onSaveInstanceState(Bundle out) {
    }

    protected void onActivityResult(int request, int result, Intent data) {
    }

    /** Closing a page: a screen opened for this page alone closes; a tab of the app goes back to Home. */
    public void finish() {
        host.closePage(this);
    }

    /** Opening another tab's screen switches the tab in place; anything else opens as before. */
    @Override
    public void startActivity(Intent i) {
        String tab = host.tabFor(i);
        if (tab != null) {
            host.showTab(tab);
            return;
        }
        super.startActivity(i);
    }

    public final void runOnUiThread(Runnable r) {
        host.runOnUiThread(r);
    }

    public final boolean isFinishing() {
        return host.isFinishing();
    }

    public final Intent getIntent() {
        return host.getIntent();
    }

    public final boolean isDestroyed() {
        return host.isDestroyed();
    }

    public final Window getWindow() {
        return host.getWindow();
    }

    @SuppressWarnings("deprecation")
    public final void startActivityForResult(Intent i, int request) {
        host.startActivityForResult(i, request);
    }
}
