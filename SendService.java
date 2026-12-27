package az.niko;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

// Yalnız NİKO-nun hazırladığı mesajda WhatsApp-ın "göndər" düyməsini basır
public class SendService extends AccessibilityService {
    static volatile boolean ready;
    static volatile SendService self;
    static volatile long until;
    static volatile String expect = "";

    @Override protected void onServiceConnected() { ready = true; self = this; }
    @Override public boolean onUnbind(android.content.Intent i) { ready = false; self = null; return false; }
    @Override public void onInterrupt() {}

    boolean act(String what) {
        switch (what) {
            case "home": return performGlobalAction(GLOBAL_ACTION_HOME);
            case "back": return performGlobalAction(GLOBAL_ACTION_BACK);
            case "recents": return performGlobalAction(GLOBAL_ACTION_RECENTS);
            case "notifications": return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
            case "quick": return performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
            case "lock": return performGlobalAction(8);       // Android 9+
            case "screenshot": return performGlobalAction(9); // Android 9+
        }
        DisplayMetrics m = getResources().getDisplayMetrics();
        float x = m.widthPixels / 2f, y = m.heightPixels / 2f, dx = m.widthPixels * 0.35f, dy = m.heightPixels * 0.25f;
        Path path = new Path(); // "down" = səhifədə aşağı getmək (barmaq yuxarı)
        if (what.equals("down")) { path.moveTo(x, y + dy); path.lineTo(x, y - dy); }
        else if (what.equals("up")) { path.moveTo(x, y - dy); path.lineTo(x, y + dy); }
        else if (what.equals("right")) { path.moveTo(x + dx, y); path.lineTo(x - dx, y); }
        else if (what.equals("left")) { path.moveTo(x - dx, y); path.lineTo(x + dx, y); }
        else return false;
        return dispatchGesture(new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, 250)).build(), null, null);
    }

    // Ekranda yazısı olan düyməyə basır
    boolean tap(String text) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || text.isEmpty()) return false;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text))
            for (AccessibilityNodeInfo p = n; p != null; p = p.getParent())
                if (p.isClickable()) return p.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (System.currentTimeMillis() > until) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        boolean same = false;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry"))
            if (n.getText() != null && n.getText().toString().trim().equals(expect.trim())) same = true;
        if (!same) return;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send"))
            if (n.isClickable()) {
                until = 0;
                n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return;
            }
    }
}
