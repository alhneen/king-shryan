package com.kingshryan.music;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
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
    private static final int BG = Color.rgb(10, 10, 10);
    private static final int PANEL = Color.rgb(25, 25, 25);
    private static final int GOLD = Color.rgb(218, 177, 83);
    private static final int WHITE = Color.rgb(245, 242, 234);

    private final ArrayList<Song> songs = new ArrayList<>();
    private final Set<String> favorites = new HashSet<>();
    private LinearLayout root, songList;
    private TextView countLabel, nowTitle, nowArtist, playButton;
    private MediaController controller;
    private ListenableFuture<MediaController> controllerFuture;
    private boolean showingFavorites = false;

    private static class Song {
        final long id;
        final String title, artist;
        final Uri uri;
        Song(long id, String title, String artist, Uri uri) {
            this.id = id; this.title = title; this.artist = artist; this.uri = uri;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        favorites.addAll(getPreferences(MODE_PRIVATE).getStringSet("favorites", new HashSet<>()));
        buildScreen();
        connectPlayer();
        if (hasAudioPermission()) loadSongs(); else requestAudioPermission();
    }

    private void buildScreen() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(18), dp(20), dp(12));
        root.setBackgroundColor(BG);
        setContentView(root);

        TextView brand = text("KING SHRYAN", 25, GOLD, true);
        brand.setGravity(Gravity.CENTER);
        root.addView(brand, matchWrap());

        TextView welcome = text("مرحباً بكم في عالم شريان الملك", 15, WHITE, true);
        welcome.setGravity(Gravity.CENTER);
        root.addView(welcome, matchWrap());

        TextView subtitle = text("موسيقى نيالا بين يديك · مكتبتك الموسيقية", 12, GOLD, false);
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle, matchWrap());

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(0, dp(18), 0, dp(12));
        Button all = button("كل الأغاني");
        Button fav = button("المفضلة");
        tabs.addView(all, new LinearLayout.LayoutParams(0, dp(44), 1));
        tabs.addView(fav, new LinearLayout.LayoutParams(0, dp(44), 1));
        all.setOnClickListener(v -> { showingFavorites = false; renderSongs(); });
        fav.setOnClickListener(v -> { showingFavorites = true; renderSongs(); });
        root.addView(tabs, matchWrap());

        countLabel = text("مكتبتك الموسيقية", 14, GOLD, true);
        root.addView(countLabel, matchWrap());

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        songList = new LinearLayout(this);
        songList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(songList);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout player = new LinearLayout(this);
        player.setOrientation(LinearLayout.VERTICAL);
        player.setPadding(dp(14), dp(12), dp(14), dp(12));
        player.setBackgroundColor(PANEL);
        nowTitle = text("اختر أغنية للبدء", 16, WHITE, true);
        nowArtist = text("KING SHRYAN", 12, GOLD, false);
        nowTitle.setGravity(Gravity.CENTER);
        nowArtist.setGravity(Gravity.CENTER);
        player.addView(nowTitle, matchWrap());
        player.addView(nowArtist, matchWrap());

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        Button previous = button("السابق");
        playButton = text("▶", 25, GOLD, true);
        playButton.setGravity(Gravity.CENTER);
        Button next = button("التالي");
        controls.addView(previous, new LinearLayout.LayoutParams(0, dp(48), 1));
        controls.addView(playButton, new LinearLayout.LayoutParams(dp(72), dp(48)));
        controls.addView(next, new LinearLayout.LayoutParams(0, dp(48), 1));
        previous.setOnClickListener(v -> skip(false));
        next.setOnClickListener(v -> skip(true));
        playButton.setOnClickListener(v -> togglePlayback());
        player.addView(controls, matchWrap());
        root.addView(player, matchWrap());
    }

    private void connectPlayer() {
        SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                controller = controllerFuture.get();
                controller.addListener(new Player.Listener() {
                    @Override public void onMediaItemTransition(@Nullable MediaItem item, int reason) { updateNowPlaying(); }
                    @Override public void onIsPlayingChanged(boolean isPlaying) { playButton.setText(isPlaying ? "Ⅱ" : "▶"); }
                });
                updateNowPlaying();
            } catch (Exception e) {
                Toast.makeText(this, "تعذر تشغيل مشغل الموسيقى", Toast.LENGTH_LONG).show();
            }
        }, Runnable::run);
    }

    private boolean hasAudioPermission() {
        String permission = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAudioPermission() {
        String permission = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        ActivityCompat.requestPermissions(this, new String[]{permission}, AUDIO_PERMISSION);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == AUDIO_PERMISSION && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) loadSongs();
        else Toast.makeText(this, "اسمح للتطبيق بالوصول إلى ملفات الصوت لعرض أغاني الهاتف", Toast.LENGTH_LONG).show();
    }

    private void loadSongs() {
        songs.clear();
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST};
        try (Cursor c = getContentResolver().query(collection, projection,
                MediaStore.Audio.Media.IS_MUSIC + " != 0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC")) {
            if (c != null) while (c.moveToNext()) {
                long id = c.getLong(0);
                String title = c.getString(1);
                String artist = c.getString(2);
                Uri uri = ContentUris.withAppendedId(collection, id);
                songs.add(new Song(id, title == null ? "بدون عنوان" : title,
                        artist == null ? "فنان غير معروف" : artist, uri));
            }
        } catch (Exception e) {
            Toast.makeText(this, "تعذر قراءة مكتبة الأغاني", Toast.LENGTH_LONG).show();
        }
        renderSongs();
    }

    private void renderSongs() {
        songList.removeAllViews();
        int shown = 0;
        for (Song song : songs) {
            if (showingFavorites && !favorites.contains(String.valueOf(song.id))) continue;
            shown++;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(9), dp(12), dp(9));
            row.setBackgroundColor(PANEL);
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView title = text(song.title, 15, WHITE, true);
            TextView artist = text(song.artist, 12, GOLD, false);
            info.addView(title, matchWrap());
            info.addView(artist, matchWrap());
            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
            Button favorite = button(favorites.contains(String.valueOf(song.id)) ? "★" : "☆");
            favorite.setTextColor(GOLD);
            favorite.setOnClickListener(v -> {
                String key = String.valueOf(song.id);
                if (!favorites.add(key)) favorites.remove(key);
                getPreferences(MODE_PRIVATE).edit().putStringSet("favorites", new HashSet<>(favorites)).apply();
                renderSongs();
            });
            row.addView(favorite, new LinearLayout.LayoutParams(dp(48), dp(44)));
            row.setOnClickListener(v -> playSong(song));
            LinearLayout.LayoutParams lp = matchWrap();
            lp.bottomMargin = dp(7);
            songList.addView(row, lp);
        }
        countLabel.setText(showingFavorites ? "المفضلة · " + shown : "مكتبة الهاتف · " + shown + " أغنية");
        if (shown == 0) {
            TextView empty = text(showingFavorites ? "لم تضف أغاني للمفضلة بعد" : "لم نعثر على أغاني في الهاتف", 14, WHITE, false);
            empty.setGravity(Gravity.CENTER);
            songList.addView(empty, new LinearLayout.LayoutParams(-1, dp(100)));
        }
    }

    private void playSong(Song song) {
        if (controller == null) { Toast.makeText(this, "المشغل يستعد، حاول بعد لحظة", Toast.LENGTH_SHORT).show(); return; }
        ArrayList<MediaItem> items = new ArrayList<>();
        int selected = 0;
        for (Song s : songs) {
            if (s.id == song.id) selected = items.size();
            MediaMetadata metadata = new MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).build();
            items.add(new MediaItem.Builder().setMediaId(String.valueOf(s.id)).setUri(s.uri).setMediaMetadata(metadata).build());
        }
        controller.setMediaItems(items, selected, 0);
        controller.prepare();
        controller.play();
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
        if (controller == null) return;
        MediaMetadata m = controller.getMediaMetadata();
        nowTitle.setText(m.title == null ? "اختر أغنية للبدء" : m.title);
        nowArtist.setText(m.artist == null ? "KING SHRYAN" : m.artist);
        playButton.setText(controller.isPlaying() ? "Ⅱ" : "▶");
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0, dp(5), 0, dp(5));
        return t;
    }

    private Button button(String value) {
        Button b = new Button(this);
        b.setText(value); b.setTextColor(GOLD); b.setTextSize(13);
        b.setAllCaps(false); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PANEL));
        return b;
    }

    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override protected void onDestroy() {
        if (controllerFuture != null) MediaController.releaseFuture(controllerFuture);
        super.onDestroy();
    }
}
