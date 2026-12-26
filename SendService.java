package az.niko;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

// Yalnız NİKO-nun hazırladığı mesajda WhatsApp-ın "göndər" düyməsini basır
public class SendService extends AccessibilityService {
    static volatile boolean ready;
    static volatile long until;
    static volatile String expect = "";

    @Override protected void onServiceConnected() { ready = true; }
    @Override public boolean onUnbind(android.content.Intent i) { ready = false; return false; }
    @Override public void onInterrupt() {}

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
