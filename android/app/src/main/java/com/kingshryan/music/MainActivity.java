package com.kingshryan.music;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.MediaStore;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.PopupMenu;
import android.widget.EditText;
import android.text.InputType;
import android.app.AlertDialog;
import android.widget.Switch;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int AUDIO_PERMISSION = 41;
    private static final int BG = Color.rgb(8,8,8);
    private static final int PANEL = Color.rgb(24,21,16);
    private static final int GOLD = Color.rgb(214,173,85);
    private static final int PALE_GOLD = Color.rgb(245,221,160);
    private static final int WHITE = Color.rgb(245,242,234);

    private final ArrayList<Song> songs = new ArrayList<>();
    private final Set<String> favorites = new HashSet<>();
    private LinearLayout root, content, songList, playerPanel;
    private TextView nowTitle, nowArtist, playButton, currentTime, durationText;
    private SeekBar progress;
    private MediaController controller;
    private ListenableFuture<MediaController> controllerFuture;
    private String currentView = "home";
    private boolean shuffle = false;
    private int repeatMode = 0;
    private final Handler handler = new Handler();
    private final Runnable progressTask = new Runnable() {
        @Override public void run() {
            if (controller != null && controller.getMediaItemCount() > 0) {
                long pos = controller.getCurrentPosition(), dur = controller.getDuration();
                if (dur > 0) {
                    progress.setMax(1000);
                    progress.setProgress((int)Math.max(0, Math.min(1000, (pos * 1000L) / dur)));
                    currentTime.setText(time(pos));
                    durationText.setText(time(dur));
                }
                playButton.setText(controller.isPlaying() ? "Ⅱ" : "▶");
            }
            handler.postDelayed(this, 500);
        }
    };

    private static class Song {
        final long id; final String title, artist; final Uri uri;
        Song(long id, String title, String artist, Uri uri) {
            this.id=id; this.title=title; this.artist=artist; this.uri=uri;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        favorites.addAll(getPreferences(MODE_PRIVATE).getStringSet("favorites", new HashSet<>()));
        buildShell();
        connectPlayer();
        if (hasAudioPermission()) loadSongs(); else requestAudioPermission();
        showHome();
        handler.post(progressTask);
    }

    private void buildShell() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(14), dp(6), dp(10), dp(6));
        toolbar.setBackgroundColor(Color.rgb(13,13,13));
        TextView brand = text("KING SHRYAN", 17, PALE_GOLD, true);
        toolbar.addView(brand, new LinearLayout.LayoutParams(0, dp(46), 1));
        Button menuButton = playerButton("⋮");
        menuButton.setTextSize(27);
        toolbar.addView(menuButton, new LinearLayout.LayoutParams(dp(48), dp(46)));
        menuButton.setOnClickListener(v -> showMainMenu(menuButton));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(54)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(15), dp(10), dp(15), dp(14));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        buildPlayer();
        root.addView(playerPanel, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER);
        nav.setBackgroundColor(Color.rgb(16,16,16));
        nav.setPadding(dp(3), dp(7), dp(3), dp(7));
        addNav(nav, "⌂", "الرئيسية", "home");
        addNav(nav, "♛", "المكتبة", "king");
        addNav(nav, "♡", "المفضلة", "favorites");
        addNav(nav, "♫", "قوائمي", "playlists");
        root.addView(nav, new LinearLayout.LayoutParams(-1, dp(62)));
    }


    private void showMainMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 1, "الإعدادات");
        menu.getMenu().add(0, 2, 2, "خيارات التطبيق");
        menu.getMenu().add(0, 3, 3, "المظهر واللغة");
        menu.getMenu().add(0, 4, 4, "الصوت ومؤقت النوم");
        menu.getMenu().add(0, 5, 5, "مكتبتي الموسيقية");
        menu.getMenu().add(0, 6, 6, "الأغاني المفضلة");
        menu.getMenu().add(0, 7, 7, "قوائم التشغيل");
        menu.getMenu().add(0, 8, 8, "البث المباشر");
        menu.getMenu().add(0, 9, 9, "مكتب التوزيع 🔒");
        menu.getMenu().add(0, 10, 10, "حول KING SHRYAN");
        menu.getMenu().add(0, 11, 11, "سياسة الخصوصية");
        menu.getMenu().add(0, 12, 12, "مشاركة التطبيق");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: showSettings(); return true;
                case 2: showAppOptions(); return true;
                case 3: showAppearanceOptions(); return true;
                case 4: showAudioOptions(); return true;
                case 5: openSection("king"); return true;
                case 6: openSection("favorites"); return true;
                case 7: openSection("playlists"); return true;
                case 8: showInfoScreen("البث المباشر", "سيتم تفعيل البث المباشر بعد ربط مصدر بث مرخّص ومستقر."); return true;
                case 9: showDistributionLogin(); return true;
                case 10: showAbout(); return true;
                case 11: showInfoScreen("سياسة الخصوصية", "يحترم KING SHRYAN خصوصيتك. تُستخدم صلاحية ملفات الصوت لعرض الأغاني الموجودة على هاتفك وتشغيلها."); return true;
                case 12:
                    try {
                        android.content.Intent share = new android.content.Intent(android.content.Intent.ACTION_SEND);
                        share.setType("text/plain");
                        share.putExtra(android.content.Intent.EXTRA_TEXT, "KING SHRYAN - شريان الملك");
                        startActivity(android.content.Intent.createChooser(share, "مشاركة KING SHRYAN"));
                    } catch (Exception ignored) {}
                    return true;
            }
            return false;
        });
        menu.show();
    }

    private void prepareUtilityScreen(String title) {
        content.removeAllViews();
        currentView = "utility";
        addText(content, "‹  " + title, 21, PALE_GOLD, true);
        space(content, 12);
    }

    private void addUtilityRow(String title, String subtitle, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(13), dp(10), dp(13), dp(10));
        row.setBackground(round(PANEL, Color.rgb(85,64,31), 12));
        addText(row, title, 14, PALE_GOLD, true);
        addText(row, subtitle, 11, Color.rgb(195,185,165), false);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(8);
        content.addView(row, lp);
        row.setOnClickListener(v -> action.run());
    }

    private void addSettingSwitch(String title, String key, boolean defaultValue) {
        Switch toggle = new Switch(this);
        toggle.setText(title);
        toggle.setTextColor(PALE_GOLD);
        toggle.setTextSize(14);
        toggle.setButtonTintList(android.content.res.ColorStateList.valueOf(GOLD));
        toggle.setChecked(getPreferences(MODE_PRIVATE).getBoolean(key, defaultValue));
        toggle.setOnCheckedChangeListener((button, checked) ->
                getPreferences(MODE_PRIVATE).edit().putBoolean(key, checked).apply());
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(10);
        content.addView(toggle, lp);
    }

    private void showSettings() {
        prepareUtilityScreen("الإعدادات");
        addText(content, "المظهر", 15, GOLD, true);
        addSettingSwitch("الوضع الليلي", "setting_dark", true);
        addSettingSwitch("تقليل الحركة والمؤثرات", "setting_reduce_motion", false);
        addText(content, "التشغيل", 15, GOLD, true);
        addSettingSwitch("استمرار التشغيل عند الانتقال بين الأقسام", "setting_keep_playing", true);
        addSettingSwitch("استعادة آخر حالة تشغيل", "setting_restore_playback", false);
        addText(content, "الإشعارات", 15, GOLD, true);
        addSettingSwitch("إشعارات الأغاني الجديدة", "setting_new_music_notifications", true);
        addSettingSwitch("إشعارات البث المباشر", "setting_live_notifications", true);
        addUtilityRow("اللغة", "العربية حالياً", () -> showInfoScreen("اللغة", "واجهة التطبيق الحالية باللغة العربية. ستضاف خيارات اللغات في تحديث لاحق."));
    }

    private void showAppOptions() {
        prepareUtilityScreen("خيارات التطبيق");
        addSettingSwitch("التشغيل العشوائي", "option_shuffle", false);
        addSettingSwitch("تكرار قائمة التشغيل", "option_repeat_list", false);
        addSettingSwitch("إظهار الأغاني المخفية", "option_show_hidden", false);
        addUtilityRow("مسح سجل الاستماع", "إزالة سجل الاستماع المحفوظ على هذا الجهاز", () ->
                new AlertDialog.Builder(this).setTitle("مسح سجل الاستماع")
                        .setMessage("لا يوجد سجل استماع سحابي مرتبط حالياً. يمكنك متابعة استخدام التطبيق.")
                        .setPositiveButton("حسناً", null).show());
        addUtilityRow("إعادة ضبط تفضيلات التطبيق", "إعادة مفاتيح الخيارات إلى قيمها الافتراضية", () -> {
            getPreferences(MODE_PRIVATE).edit().clear().apply();
            Toast.makeText(this, "تمت إعادة ضبط التفضيلات المحلية", Toast.LENGTH_SHORT).show();
            showSettings();
        });
    }

    private void showAppearanceOptions() {
        prepareUtilityScreen("المظهر واللغة");
        addSettingSwitch("الوضع الليلي", "setting_dark", true);
        addUtilityRow("اللون الملكي", "الأسود والذهبي", () -> Toast.makeText(this, "تم اعتماد الأسود والذهبي", Toast.LENGTH_SHORT).show());
        addUtilityRow("لغة التطبيق", "العربية", () -> showInfoScreen("اللغة", "اللغة العربية هي اللغة المتاحة حالياً."));
    }

    private void showAudioOptions() {
        prepareUtilityScreen("الصوت ومؤقت النوم");
        addUtilityRow("جودة الصوت", "تعتمد على جودة ملف الأغنية الأصلي", () ->
                showInfoScreen("جودة الصوت", "يتم تشغيل الملف بجودته الأصلية؛ لا نغيّر جودة الملف."));
        addUtilityRow("مؤقت إيقاف الموسيقى", "إيقاف التشغيل بعد مدة محددة", () -> {
            String[] choices = {"15 دقيقة", "30 دقيقة", "45 دقيقة", "60 دقيقة"};
            new AlertDialog.Builder(this).setTitle("مؤقت إيقاف الموسيقى")
                    .setItems(choices, (dialog, which) -> {
                        int minutes = (which + 1) * 15;
                        new Handler().postDelayed(() -> {
                            if (controller != null) controller.pause();
                            Toast.makeText(this, "تم إيقاف الموسيقى بواسطة المؤقت", Toast.LENGTH_SHORT).show();
                        }, minutes * 60L * 1000L);
                        Toast.makeText(this, "تم ضبط المؤقت على " + choices[which], Toast.LENGTH_SHORT).show();
                    }).show();
        });
        addSettingSwitch("التشغيل التلقائي للأغنية التالية", "setting_autoplay", true);
    }

    private void showAbout() {
        prepareUtilityScreen("حول KING SHRYAN");
        addCenteredText("♛", 42, PALE_GOLD, true);
        addCenteredText("KING SHRYAN", 24, PALE_GOLD, true);
        addCenteredText("شريان الملك", 16, WHITE, true);
        space(content, 12);
        addUtilityRow("نبذة عن التطبيق", "مكتبتك الموسيقية للاستماع إلى الأغاني وإدارة المفضلة وقوائم التشغيل.", () -> {});
        addUtilityRow("الإصدار", "الإصدار التجريبي · BETA", () -> {});
        addUtilityRow("حقوق الملكية", "© KING SHRYAN", () -> {});
        addUtilityRow("التواصل مع مكتب التوزيع", "قنوات التواصل الرسمية ستضاف لاحقاً", () ->
                Toast.makeText(this, "لم تتم إضافة وسيلة تواصل بعد", Toast.LENGTH_SHORT).show());
    }

    private void showInfoScreen(String title, String message) {
        prepareUtilityScreen(title);
        addText(content, message, 14, WHITE, false);
    }

    private void showDistributionLogin() {
        String savedHash = getPreferences(MODE_PRIVATE).getString("distribution_pin_hash", null);
        boolean firstSetup = savedHash == null;
        EditText pin = new EditText(this);
        pin.setSingleLine(true);
        pin.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pin.setHint(firstSetup ? "أنشئ كلمة مرور للمكتب" : "أدخل كلمة مرور المكتب");
        new AlertDialog.Builder(this)
                .setTitle(firstSetup ? "إنشاء كلمة مرور مكتب التوزيع" : "دخول مكتب التوزيع")
                .setMessage(firstSetup ? "أنشئ كلمة مرور خاصة بهذا الجهاز. لا تستخدم كلمة مرور حساباتك الأخرى." : "هذه اللوحة مخصصة لمسؤول التوزيع.")
                .setView(pin)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton(firstSetup ? "حفظ" : "دخول", (dialog, which) -> {
                    String value = pin.getText().toString();
                    if (value.trim().length() < 6) {
                        Toast.makeText(this, "كلمة المرور يجب أن تكون 6 أحرف على الأقل", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String hash = hashPin(value);
                    if (firstSetup) {
                        getPreferences(MODE_PRIVATE).edit().putString("distribution_pin_hash", hash).apply();
                        showDistributionPanel();
                    } else if (hash.equals(savedHash)) {
                        showDistributionPanel();
                    } else {
                        Toast.makeText(this, "كلمة المرور غير صحيحة", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private String hashPin(String value) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : bytes) out.append(String.format(Locale.US, "%02x", b));
            return out.toString();
        } catch (Exception e) { return ""; }
    }

    private void showDistributionPanel() {
        prepareUtilityScreen("مكتب التوزيع");
        addText(content, "لوحة إدارة KING SHRYAN", 16, PALE_GOLD, true);
        addText(content, "الدخول محلي على هذا الجهاز فقط. حماية الرفع السحابي تحتاج مصادقة على الخادم أيضاً.", 11, Color.rgb(220,185,110), false);
        addUtilityRow("إضافة أغنية", "اختيار ملف صوتي من الهاتف", () ->
                showInfoScreen("إضافة أغنية", "واجهة اختيار الملف جاهزة كخطوة تالية. لم يتم ربط الرفع إلى TeraBox أو خادم التخزين بعد."));
        addUtilityRow("إدارة المكتبة", "مراجعة الأغاني المنشورة", () ->
                showInfoScreen("إدارة المكتبة", "إدارة المكتبة السحابية ستعمل بعد ربط واجهة التخزين."));
        addUtilityRow("إحصائيات الاستماع", "عدد الأغاني والمستمعين", () ->
                showInfoScreen("الإحصائيات", "لا توجد إحصائيات سحابية حتى الآن."));
    }

    private void showHome() {
        currentView = "home";
        content.removeAllViews();
        ImageView logo = new ImageView(this);
        try { logo.setImageResource(R.drawable.royal_logo); } catch (Exception ignored) {}
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(116), dp(116));
        logoLp.gravity = Gravity.CENTER;
        logoLp.bottomMargin = dp(3);
        content.addView(logo, logoLp);

        addCenteredText("KING SHRYAN", 25, PALE_GOLD, true);
        addCenteredText("مرحباً بكم في عالم شريان الملك", 15, WHITE, true);
        addCenteredText("موسيقى نيالا بين يديك · مكتبتك الموسيقية", 12, GOLD, false);
        space(content, 18);
        addText(content, "ROYAL MUSIC EXPERIENCE", 10, GOLD, true);
        addText(content, "مكتبتك الموسيقية", 20, PALE_GOLD, true);
        space(content, 8);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(categoryCard("♛", "مكتبة شريان الملك", "استمع إلى مختاراتنا الموسيقية", "king"), new LinearLayout.LayoutParams(0, dp(148), 1));
        row1.addView(categoryCard("♫", "أغاني الهاتف", "موسيقاك المحفوظة على هاتفك", "phone"), cardGapParams());
        content.addView(row1, matchWrap());

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(categoryCard("♡", "المفضلة", "الأغاني الأقرب إلى قلبك", "favorites"), new LinearLayout.LayoutParams(0, dp(148), 1));
        row2.addView(categoryCard("☷", "قوائم التشغيل", "أنشئ مجموعاتك الموسيقية", "playlists"), cardGapParams());
        content.addView(row2, matchWrap());

        LinearLayout banner = new LinearLayout(this);
        banner.setGravity(Gravity.CENTER);
        banner.setPadding(dp(10), dp(15), dp(10), dp(15));
        banner.setBackground(round(Color.rgb(29,23,14), GOLD, 15));
        TextView crown = text("♛", 38, PALE_GOLD, true);
        banner.addView(crown);
        LinearLayout bannerText = new LinearLayout(this);
        bannerText.setOrientation(LinearLayout.VERTICAL);
        bannerText.setPadding(dp(12), 0, 0, 0);
        bannerText.addView(text("KING SHRYAN", 18, PALE_GOLD, true));
        bannerText.addView(text("عِش تجربة موسيقية بطابع ملكي", 11, WHITE, false));
        banner.addView(bannerText);
        LinearLayout.LayoutParams bp = matchWrap(); bp.topMargin = dp(14);
        content.addView(banner, bp);
    }

    private LinearLayout categoryCard(String icon, String title, String subtitle, String target) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(11), dp(10), dp(11), dp(10));
        card.setBackground(round(Color.rgb(29,25,18), Color.rgb(85,64,31), 15));
        TextView ic = text(icon, 25, PALE_GOLD, true);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(round(Color.rgb(45,35,19), GOLD, 10));
        card.addView(ic, new LinearLayout.LayoutParams(dp(39), dp(39)));
        TextView name = text(title, 13, PALE_GOLD, true);
        LinearLayout.LayoutParams np = matchWrap(); np.topMargin = dp(5);
        card.addView(name, np);
        TextView sub = text(subtitle, 10, Color.rgb(190,181,163), false);
        card.addView(sub, matchWrap());
        TextView action = text("افتح القسم  ←", 10, GOLD, true);
        LinearLayout.LayoutParams ap = matchWrap(); ap.topMargin = dp(5);
        card.addView(action, ap);
        card.setOnClickListener(v -> openSection(target));
        return card;
    }

    private LinearLayout.LayoutParams cardGapParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(148), 1);
        p.leftMargin = dp(9); return p;
    }

    private void openSection(String section) {
        currentView = section;
        content.removeAllViews();
        if ("home".equals(section)) { showHome(); return; }
        String heading = "king".equals(section) ? "♛ مكتبة شريان الملك" :
                "phone".equals(section) ? "♫ أغاني الهاتف" :
                "favorites".equals(section) ? "♡ الأغاني المفضلة" : "☷ قوائم التشغيل";
        addText(content, heading, 21, PALE_GOLD, true);
        space(content, 10);
        if ("king".equals(section)) {
            addText(content, "مكتبة شريان الملك", 15, WHITE, true);
            addText(content, "سيتم عرض أغاني مكتبة شريان الملك هنا.", 12, GOLD, false);
        } else if ("playlists".equals(section)) {
            addText(content, "قوائم التشغيل", 15, WHITE, true);
            addText(content, "قوائمك الموسيقية ستظهر هنا.", 12, GOLD, false);
        } else {
            renderSongs(section.equals("favorites"));
        }
    }

    private void renderSongs(boolean onlyFavorites) {
        if (songs.isEmpty()) {
            TextView empty = text("لم نعثر على أغاني في الهاتف", 14, WHITE, false);
            empty.setGravity(Gravity.CENTER);
            content.addView(empty, new LinearLayout.LayoutParams(-1, dp(100)));
            return;
        }
        int count = 0;
        for (Song song : songs) {
            if (onlyFavorites && !favorites.contains(String.valueOf(song.id))) continue;
            count++;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(round(PANEL, Color.rgb(59,48,30), 12));
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(text(song.title, 14, PALE_GOLD, true));
            info.addView(text(song.artist, 11, Color.LTGRAY, false));
            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
            Button fav = smallButton(favorites.contains(String.valueOf(song.id)) ? "♥" : "♡");
            fav.setOnClickListener(v -> {
                String key = String.valueOf(song.id);
                if (!favorites.add(key)) favorites.remove(key);
                getPreferences(MODE_PRIVATE).edit().putStringSet("favorites", new HashSet<>(favorites)).apply();
                openSection(currentView);
            });
            row.addView(fav, new LinearLayout.LayoutParams(dp(42), dp(42)));
            row.setOnClickListener(v -> playSong(song));
            LinearLayout.LayoutParams rp = matchWrap(); rp.bottomMargin = dp(7);
            content.addView(row, rp);
        }
        if (count == 0) addText(content, "لم تضف أغاني للمفضلة بعد", 13, WHITE, false);
    }

    private void buildPlayer() {
        if (playerPanel != null) return;
        playerPanel = new LinearLayout(this);
        playerPanel.setOrientation(LinearLayout.VERTICAL);
        playerPanel.setPadding(dp(12), dp(8), dp(12), dp(8));
        playerPanel.setBackground(round(Color.rgb(25,20,12), GOLD, 14));

        LinearLayout info = new LinearLayout(this);
        info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        nowTitle = text("لا توجد أغنية", 13, PALE_GOLD, true);
        nowArtist = text("KING SHRYAN", 10, Color.LTGRAY, false);
        names.addView(nowTitle); names.addView(nowArtist);
        info.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        Button heart = smallButton("♡");
        heart.setOnClickListener(v -> toggleCurrentFavorite());
        info.addView(heart);
        playerPanel.addView(info);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        Button shuffleBtn = playerButton("⤨");
        Button prev = playerButton("⏮");
        playButton = text("▶", 22, Color.BLACK, true);
        playButton.setGravity(Gravity.CENTER);
        playButton.setBackground(round(PALE_GOLD, PALE_GOLD, 50));
        Button next = playerButton("⏭");
        Button repeatBtn = playerButton("🔁");
        controls.addView(shuffleBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));
        controls.addView(prev, new LinearLayout.LayoutParams(dp(48), dp(42)));
        controls.addView(playButton, new LinearLayout.LayoutParams(dp(45), dp(42)));
        controls.addView(next, new LinearLayout.LayoutParams(dp(48), dp(42)));
        controls.addView(repeatBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));
        shuffleBtn.setOnClickListener(v -> { shuffle = !shuffle; shuffleBtn.setTextColor(shuffle ? PALE_GOLD : GOLD); });
        prev.setOnClickListener(v -> skip(false));
        next.setOnClickListener(v -> skip(true));
        playButton.setOnClickListener(v -> togglePlayback());
        repeatBtn.setOnClickListener(v -> {
            repeatMode = (repeatMode + 1) % 3;
            repeatBtn.setText(repeatMode == 2 ? "🔂" : "🔁");
            repeatBtn.setTextColor(repeatMode == 0 ? GOLD : PALE_GOLD);
        });
        playerPanel.addView(controls);

        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        currentTime = text("0:00", 9, WHITE, false);
        durationText = text("0:00", 9, WHITE, false);
        progress = new SeekBar(this);
        progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(GOLD));
        progress.setThumbTintList(android.content.res.ColorStateList.valueOf(PALE_GOLD));
        seekRow.addView(currentTime);
        seekRow.addView(progress, new LinearLayout.LayoutParams(0, dp(25), 1));
        seekRow.addView(durationText);
        playerPanel.addView(seekRow);
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int value, boolean user) {
                if (user && controller != null && controller.getDuration() > 0)
                    controller.seekTo((long)(controller.getDuration() * (value / 1000.0)));
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
    }

    private void connectPlayer() {
        SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                controller = controllerFuture.get();
                controller.addListener(new Player.Listener() {
                    @Override public void onMediaItemTransition(@Nullable MediaItem item, int reason) { updateNowPlaying(); }
                    @Override public void onIsPlayingChanged(boolean playing) { if (playButton != null) playButton.setText(playing ? "Ⅱ" : "▶"); }
                });
                updateNowPlaying();
            } catch (Exception e) { Toast.makeText(this, "تعذر تشغيل مشغل الموسيقى", Toast.LENGTH_LONG).show(); }
        }, Runnable::run);
    }

    private boolean hasAudioPermission() {
        String p = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        return ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED;
    }
    private void requestAudioPermission() {
        String p = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        ActivityCompat.requestPermissions(this, new String[]{p}, AUDIO_PERMISSION);
    }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        super.onRequestPermissionsResult(r,p,g);
        if (r == AUDIO_PERMISSION && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) loadSongs();
        else Toast.makeText(this, "اسمح للتطبيق بالوصول إلى ملفات الصوت", Toast.LENGTH_LONG).show();
    }
    private void loadSongs() {
        songs.clear();
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST};
        try (Cursor c = getContentResolver().query(collection, projection, MediaStore.Audio.Media.IS_MUSIC + " != 0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC")) {
            if (c != null) while (c.moveToNext()) {
                long id = c.getLong(0);
                String title = c.getString(1), artist = c.getString(2);
                songs.add(new Song(id, title == null ? "بدون عنوان" : title, artist == null ? "فنان غير معروف" : artist, ContentUris.withAppendedId(collection,id)));
            }
        } catch (Exception e) { Toast.makeText(this, "تعذر قراءة مكتبة الأغاني", Toast.LENGTH_LONG).show(); }
        if ("phone".equals(currentView) || "favorites".equals(currentView)) openSection(currentView);
    }

    private void playSong(Song selected) {
        if (controller == null) { Toast.makeText(this, "المشغل يستعد، حاول بعد لحظة", Toast.LENGTH_SHORT).show(); return; }
        ArrayList<MediaItem> items = new ArrayList<>();
        int index = 0;
        for (Song s : songs) {
            if (s.id == selected.id) index = items.size();
            MediaMetadata meta = new MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).build();
            items.add(new MediaItem.Builder().setMediaId(String.valueOf(s.id)).setUri(s.uri).setMediaMetadata(meta).build());
        }
        controller.setMediaItems(items, index, 0); controller.prepare(); controller.play();
        updateNowPlaying();
    }
    private void togglePlayback() {
        if (controller == null) return;
        if (controller.isPlaying()) controller.pause();
        else if (controller.getMediaItemCount() > 0) controller.play();
        updateNowPlaying();
    }
    private void skip(boolean forward) {
        if (controller == null || controller.getMediaItemCount() == 0) return;
        if (forward) controller.seekToNextMediaItem(); else controller.seekToPreviousMediaItem();
    }
    private void updateNowPlaying() {
        if (controller == null || nowTitle == null) return;
        MediaMetadata m = controller.getMediaMetadata();
        nowTitle.setText(m.title == null ? "اختر أغنية للبدء" : m.title);
        nowArtist.setText(m.artist == null ? "KING SHRYAN" : m.artist);
        playButton.setText(controller.isPlaying() ? "Ⅱ" : "▶");
    }
    private void toggleCurrentFavorite() {
        if (controller == null || controller.getCurrentMediaItem() == null) return;
        String key = controller.getCurrentMediaItem().mediaId;
        if (!favorites.add(key)) favorites.remove(key);
        getPreferences(MODE_PRIVATE).edit().putStringSet("favorites", new HashSet<>(favorites)).apply();
    }
    private void addNav(LinearLayout nav, String icon, String label, String target) {
        LinearLayout item = new LinearLayout(this); item.setOrientation(LinearLayout.VERTICAL); item.setGravity(Gravity.CENTER);
        TextView i = text(icon, 20, PALE_GOLD, true); i.setGravity(Gravity.CENTER);
        TextView t = text(label, 9, Color.rgb(205,195,174), false); t.setGravity(Gravity.CENTER);
        item.addView(i); item.addView(t);
        nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
        item.setOnClickListener(v -> openSection(target));
    }
    private Button smallButton(String value) { Button b = playerButton(value); return b; }
    private Button playerButton(String value) {
        Button b = new Button(this); b.setText(value); b.setTextColor(GOLD); b.setTextSize(18);
        b.setAllCaps(false); b.setPadding(0,0,0,0);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.TRANSPARENT));
        return b;
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0, dp(3), 0, dp(3)); return t;
    }
    private void addText(LinearLayout parent, String value, int size, int color, boolean bold) { parent.addView(text(value,size,color,bold), matchWrap()); }
    private void addCenteredText(String value, int size, int color, boolean bold) { TextView t=text(value,size,color,bold); t.setGravity(Gravity.CENTER); content.addView(t,matchWrap()); }
    private void space(LinearLayout parent, int h) { View v=new View(this); parent.addView(v,new LinearLayout.LayoutParams(1,dp(h))); }
    private GradientDrawable round(int color, int stroke, int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); d.setStroke(dp(1),stroke); return d;
    }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1,-2); }
    private int dp(int v) { return (int)(v*getResources().getDisplayMetrics().density+0.5f); }
    private String time(long ms) { long s=Math.max(0,ms/1000); return String.format(Locale.US,"%d:%02d",s/60,s%60); }

    @Override protected void onDestroy() {
        handler.removeCallbacks(progressTask);
        if (controllerFuture != null) MediaController.releaseFuture(controllerFuture);
        super.onDestroy();
    }
}
