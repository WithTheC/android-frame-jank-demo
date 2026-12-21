package dev.fluency.jank.demo;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;
import dev.fluency.jank.FrameGapRule;
import dev.fluency.jank.FrameJankMonitor;

public final class MainActivity extends Activity {
    private static final int INK = 0xff172d32, MUTED = 0xff476066, TEAL = 0xff00695c;
    private final FrameGapRule rule = new FrameGapRule();
    private FrameJankMonitor monitor;
    private TextView live, replay;
    private boolean captureNext;
    private int count;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(INK);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xffeff4f2);
        LinearLayout page = column();
        page.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(page);
        setContentView(scroll);
        label(page, "帧间隔实验室", 30, INK, true);
        label(page, "主线程相邻两次帧回调到达后，SDK 计算实际间隔 Δ。", 15, MUTED, false);
        LinearLayout ruleCard = card(page, INK);
        label(ruleCard, rule.minMs + " ms  <  Δ  <  " + FrameGapRule.MAX_MS + " ms", 22, 0xffffffff, true);
        label(ruleCard, "两端均为开区间，按纳秒比较。", 14, 0xffc8e8df, false);

        LinearLayout liveCard = card(page, 0xffffffff);
        label(liveCard, "真机观测", 21, INK, true);
        label(liveCard, "阻塞主线程后，后台 watchdog 可先触发。下一帧到达时显示实测结果。", 14, MUTED, false);
        live = label(liveCard, "", 16, TEAL, false);
        live.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout actions = row(liveCard);
        button(actions, "采一个帧间隔", v -> captureNext = true);
        button(actions, "阻塞 200 ms", v -> {
            captureNext = true;
            SystemClock.sleep(200);
        });

        LinearLayout replayCard = card(page, 0xffffffff);
        label(replayCard, "边界回放", 21, INK, true);
        label(replayCard, "选择合成的回调间隔，查看同一条 SDK 规则的结果。", 14, MUTED, false);
        replay = label(replayCard, "", 16, TEAL, false);
        replay.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout nearMin = row(replayCard);
        long minNs = rule.minMs * 1_000_000L;
        long maxNs = FrameGapRule.MAX_MS * 1_000_000L;
        example(nearMin, rule.minMs + " ms", minNs);
        example(nearMin, rule.minMs + " ms + 1 ns", minNs + 1);
        LinearLayout nearMax = row(replayCard);
        example(nearMax, "上限 − 1 ns", maxNs - 1);
        example(nearMax, "恰好上限", maxNs);
        showExample(minNs);

        monitor = new FrameJankMonitor(rule, (decision, watchdogFired) -> {
            if (decision.verdict == FrameGapRule.Verdict.FIRST_FRAME) return;
            if (decision.verdict == FrameGapRule.Verdict.JANK) count++;
            if (captureNext || watchdogFired || decision.verdict == FrameGapRule.Verdict.JANK) {
                captureNext = false;
                String result = describe(decision) + "\nwatchdog "
                        + (watchdogFired ? "已触发" : "未触发") + "   ·   本次前台已确认 " + count + " 次";
                live.setText(result);
                Log.i("FrameJankDemo", result);
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        count = 0;
        captureNext = true;
        live.setText("等待相邻两次回调…");
        monitor.start();
    }

    @Override protected void onPause() {
        monitor.stop();
        super.onPause();
    }

    private void example(LinearLayout group, String title, long ns) {
        button(group, title, v -> showExample(ns));
    }

    private void showExample(long ns) {
        long start = 1_000_000_000L;
        FrameGapRule.Tick first = new FrameGapRule.Tick(1000, start);
        FrameGapRule.Tick second = new FrameGapRule.Tick(1000 + ns / 1_000_000, start + ns);
        replay.setText(describe(rule.evaluate(first, second)));
    }

    private String describe(FrameGapRule.Decision d) {
        String interval = d.clock == FrameGapRule.Clock.CALLBACK_NS
                ? String.format(Locale.ROOT, "%.6f", d.interval / 1_000_000.0) : Long.toString(d.interval);
        String reason;
        switch (d.verdict) {
            case AT_OR_BELOW_MIN: reason = "未超过下限"; break;
            case AT_OR_ABOVE_MAX: reason = "已达到上限，排除"; break;
            case JANK: reason = "区间内，确认卡顿"; break;
            default: return "等待下一帧";
        }
        return interval + " ms  ·  " + reason;
    }

    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }
    private LinearLayout column() {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    private LinearLayout card(LinearLayout parent, int color) {
        LinearLayout group = column();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(14));
        group.setBackground(bg);
        group.setPadding(dp(16), dp(14), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        parent.addView(group, lp);
        return group;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout group = new LinearLayout(this);
        parent.addView(group);
        return group;
    }

    private TextView label(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(0, 0, 0, dp(7));
        parent.addView(view);
        return view;
    }

    private void button(LinearLayout parent, String title, View.OnClickListener action) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextColor(TEAL);
        button.setTextSize(14);
        button.setPadding(dp(2), 0, dp(2), 0);
        button.setOnClickListener(action);
        parent.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
    }
}
