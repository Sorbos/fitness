using Toybox.Attention;
using Toybox.Graphics;
using Toybox.Lang;
using Toybox.System;
using Toybox.Timer;
using Toybox.WatchUi;

class RestView extends WatchUi.View {
    // Countdown end on System.getTimer()'s clock (ms since the watch booted); null when idle.
    hidden var endMs = null;
    hidden var totalSec = 0;
    hidden var label = "";
    // When "Go!" stops showing after the countdown ends.
    hidden var goUntilMs = null;
    hidden var timer = null;

    function initialize() {
        View.initialize();
    }

    function startRest(leftSec, total, text) {
        endMs = System.getTimer() + leftSec * 1000;
        totalSec = total > 0 ? total : leftSec;
        label = text;
        goUntilMs = null;
        startTimer();
        WatchUi.requestUpdate();
    }

    function clear() {
        endMs = null;
        goUntilMs = null;
        stopTimer();
        WatchUi.requestUpdate();
    }

    hidden function startTimer() {
        if (timer == null) {
            timer = new Timer.Timer();
            timer.start(method(:onTick), 1000, true);
        }
    }

    function stopTimer() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
    }

    function onTick() {
        var now = System.getTimer();
        if (endMs != null && now >= endMs) {
            endMs = null;
            goUntilMs = now + 5000;
            buzz();
        } else if (endMs == null && goUntilMs != null && now >= goUntilMs) {
            goUntilMs = null;
            stopTimer();
        }
        WatchUi.requestUpdate();
    }

    hidden function buzz() {
        if (Attention has :vibrate) {
            Attention.vibrate([
                new Attention.VibeProfile(100, 500),
                new Attention.VibeProfile(0, 250),
                new Attention.VibeProfile(100, 500),
                new Attention.VibeProfile(0, 250),
                new Attention.VibeProfile(100, 800)
            ]);
        }
        if (Attention has :playTone) {
            Attention.playTone(Attention.TONE_TIME_ALERT);
        }
        if (Attention has :backlight) {
            Attention.backlight(true);
        }
    }

    function onUpdate(dc) {
        var w = dc.getWidth();
        var h = dc.getHeight();
        var cx = w / 2;
        var cy = h / 2;
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();

        if (endMs != null) {
            var leftMs = endMs - System.getTimer();
            if (leftMs < 0) {
                leftMs = 0;
            }
            var left = (leftMs + 999) / 1000;
            drawRing(dc, cx, cy, (w < h ? w : h) / 2 - 6, totalSec > 0 ? left.toFloat() / totalSec : 0.0);
            dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
            dc.drawText(cx, cy - 8, Graphics.FONT_NUMBER_HOT, format(left), Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
            dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
            dc.drawText(cx, cy + h / 5, Graphics.FONT_XTINY, fit(dc, label, w * 3 / 4), Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
            dc.drawText(cx, h / 5, Graphics.FONT_XTINY, "Rest", Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
        } else if (goUntilMs != null) {
            dc.setColor(Graphics.COLOR_GREEN, Graphics.COLOR_TRANSPARENT);
            dc.drawText(cx, cy - 10, Graphics.FONT_LARGE, "Go!", Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
            dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
            dc.drawText(cx, cy + h / 5, Graphics.FONT_XTINY, fit(dc, label, w * 3 / 4), Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
        } else {
            dc.drawText(cx, cy - 14, Graphics.FONT_MEDIUM, "Ready", Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
            dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
            dc.drawText(cx, cy + 22, Graphics.FONT_XTINY, "Log a set on your phone", Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
        }
    }

    // Remaining time as a ring that empties clockwise from 12 o'clock.
    hidden function drawRing(dc, cx, cy, r, frac) {
        dc.setPenWidth(8);
        dc.setColor(Graphics.COLOR_DK_GRAY, Graphics.COLOR_TRANSPARENT);
        dc.drawCircle(cx, cy, r);
        if (frac <= 0.0) {
            return;
        }
        dc.setColor(Graphics.COLOR_BLUE, Graphics.COLOR_TRANSPARENT);
        if (frac >= 1.0) {
            dc.drawCircle(cx, cy, r);
        } else {
            var end = 90 - (360 * frac).toNumber();
            dc.drawArc(cx, cy, r, Graphics.ARC_CLOCKWISE, 90, end);
        }
    }

    hidden function format(sec) {
        return (sec / 60).format("%d") + ":" + (sec % 60).format("%02d");
    }

    // Shortens text with "..." until it fits in maxWidth pixels.
    hidden function fit(dc, text, maxWidth) {
        if (dc.getTextWidthInPixels(text, Graphics.FONT_XTINY) <= maxWidth) {
            return text;
        }
        var t = text;
        while (t.length() > 1 && dc.getTextWidthInPixels(t + "...", Graphics.FONT_XTINY) > maxWidth) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "...";
    }
}

class RestDelegate extends WatchUi.BehaviorDelegate {
    hidden var view;

    function initialize(v) {
        BehaviorDelegate.initialize();
        view = v;
    }

    // The select button (or a tap) dismisses a running countdown.
    function onSelect() {
        view.clear();
        return true;
    }
}
