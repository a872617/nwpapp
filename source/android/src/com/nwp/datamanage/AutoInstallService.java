package com.nwp.datamanage;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/** 安装界面自动点「安装 / 继续安装 / 仍要安装」，实现近似静默升级 */
public class AutoInstallService extends AccessibilityService {

    private static final String[] TEXTS = {
            "继续安装", "仍要安装", "立即安装", "安装", "确定", "继续", "允许", "INSTALL", "OK"
    };

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            for (String t : TEXTS) {
                List<AccessibilityNodeInfo> list = root.findAccessibilityNodeInfosByText(t);
                if (list == null) continue;
                for (AccessibilityNodeInfo n : list) {
                    if (n == null) continue;
                    CharSequence txt = n.getText();
                    if (txt == null || !txt.toString().trim().equals(t)) continue;
                    if (click(n)) return;
                }
            }
        } catch (Exception e) { }
    }

    private boolean click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        for (int i = 0; i < 5 && cur != null; i++) {
            if (cur.isClickable()) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            cur = cur.getParent();
        }
        return false;
    }

    @Override
    public void onInterrupt() { }
}
