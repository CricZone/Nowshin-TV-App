package com.nowshintv.iptv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.ui.PlayerView;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

public class MainActivity extends AppCompatActivity {

    private PlayerView playerView;
    private ExoPlayer player;
    private ImageView noiseView;
    private LinearLayout channelInfoLayout;
    private TextView txtChannelName;
    private ListView channelListView;
    private ProgressBar volumeBar;
    private View splashLayout;

    private ArrayList<Channel> channelList = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private ArrayList<String> channelNames = new ArrayList<>();
    private int currentChannelIndex = 0;
    
    private SharedPreferences prefs;
    private static final String DEFAULT_PLAYLIST = "https://raw.githubusercontent.com/CricZone/Nowshin-tv/refs/heads/main/playlist.m3uplaylists";
    private Handler autoUpdateHandler = new Handler(Looper.getMainLooper());
    private boolean doubleBackToExitPressedOnce = false;

    public static class Channel {
        public String name = "";
        public String url = "";
        public String logo = "";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);

        playerView = findViewById(R.id.playerView);
        noiseView = findViewById(R.id.noiseView);
        channelInfoLayout = findViewById(R.id.channelInfoLayout);
        txtChannelName = findViewById(R.id.txtChannelName);
        channelListView = findViewById(R.id.channelListView);
        volumeBar = findViewById(R.id.volumeBar);
        splashLayout = findViewById(R.id.splashLayout);

        prefs = getSharedPreferences("TV_PREFS", Context.MODE_PRIVATE);
        currentChannelIndex = prefs.getInt("LAST_CHANNEL", 0);

        initExoPlayer();
        loadPlaylist(DEFAULT_PLAYLIST);
        startAutoPlaylistUpdater();
    }

    private void initExoPlayer() {
        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
        player.setPlayWhenReady(true);

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    noiseView.setVisibility(View.GONE);
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                showNoiseAnimation();
            }
        });
    }

    private void loadPlaylist(String playlistUrl) {
        new Thread(() -> {
            try {
                URL url = new URL(playlistUrl);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));

                String line;
                Channel tempChannel = null;
                channelList.clear();
                channelNames.clear();

                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.startsWith("#EXTINF:")) {
                        tempChannel = new Channel();
                        if (line.contains("tvg-logo=\"")) {
                            tempChannel.logo = line.split("tvg-logo=\"")[1].split("\"")[0];
                        }
                        if (line.contains(",")) {
                            tempChannel.name = line.substring(line.lastIndexOf(",") + 1);
                        }
                    } else if (!line.startsWith("#") && !line.isEmpty() && tempChannel != null) {
                        tempChannel.url = line;
                        channelList.add(tempChannel);
                        channelNames.add(tempChannel.name);
                        tempChannel = null;
                    }
                }
                reader.close();

                runOnUiThread(() -> {
                    if (splashLayout.getVisibility() == View.VISIBLE) {
                        splashLayout.setVisibility(View.GONE);
                    }
                    setupChannelListView();
                    if (!channelList.isEmpty()) {
                        if (currentChannelIndex >= channelList.size()) currentChannelIndex = 0;
                        playChannel(currentChannelIndex);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();
    }

    private void playChannel(int index) {
        if (index < 0 || index >= channelList.size()) return;

        currentChannelIndex = index;
        prefs.edit().putInt("LAST_CHANNEL", index).apply();

        Channel channel = channelList.get(index);
        showChannelOSD(channel.name);

        String rawUrl = channel.url;
        String mainUrl = rawUrl;
        Map<String, String> headers = new HashMap<>();

        if (rawUrl.contains("|")) {
            String[] parts = rawUrl.split("\\|");
            mainUrl = parts[0];
            for (int i = 1; i < parts.length; i++) {
                String[] header = parts[i].split("=");
                if (header.length == 2) {
                    headers.put(header[0].trim(), header[1].trim());
                }
            }
        }

        DefaultHttpDataSource.Factory dataSourceFactory = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true);

        if (!headers.containsKey("User-Agent")) {
            dataSourceFactory.setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64)");
        }
        
        dataSourceFactory.setDefaultRequestProperties(headers);

        MediaSource mediaSource;
        Uri uri = Uri.parse(mainUrl);

        if (mainUrl.contains(".m3u8")) {
            mediaSource = new HlsMediaSource.Factory(dataSourceFactory).createMediaSource(MediaItem.fromUri(uri));
        } else {
            mediaSource = new ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(MediaItem.fromUri(uri));
        }

        player.setMediaSource(mediaSource);
        player.prepare();
        player.play();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (currentChannelIndex < channelList.size() - 1) playChannel(currentChannelIndex + 1);
                return true;

            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (currentChannelIndex > 0) playChannel(currentChannelIndex - 1);
                return true;

            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                toggleChannelList();
                return true;

            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                adjustVolume(keyCode == KeyEvent.KEYCODE_VOLUME_UP);
                return true;

            case KeyEvent.KEYCODE_BACK:
                if (channelListView.getVisibility() == View.VISIBLE) {
                    channelListView.setVisibility(View.GONE);
                    return true;
                }
                if (doubleBackToExitPressedOnce) {
                    finish();
                } else {
                    this.doubleBackToExitPressedOnce = true;
                    Toast.makeText(this, "Press BACK again to exit", Toast.LENGTH_SHORT).show();
                    new Handler().postDelayed(() -> doubleBackToExitPressedOnce = false, 2000);
                }
                return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void showChannelOSD(String name) {
        txtChannelName.setText(name);
        channelInfoLayout.setVisibility(View.VISIBLE);
        new Handler().postDelayed(() -> channelInfoLayout.setVisibility(View.GONE), 4000);
    }

    private void setupChannelListView() {
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, channelNames);
        channelListView.setAdapter(adapter);
        channelListView.setOnItemClickListener((parent, view, position, id) -> {
            playChannel(position);
            channelListView.setVisibility(View.GONE);
        });
    }

    private void toggleChannelList() {
        if (channelListView.getVisibility() == View.VISIBLE) {
            channelListView.setVisibility(View.GONE);
        } else {
            channelListView.setVisibility(View.VISIBLE);
            channelListView.requestFocus();
        }
    }

    private void adjustVolume(boolean increase) {
        AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null) {
            int flag = increase ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, flag, 0);
            
            int current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            
            volumeBar.setMax(max);
            volumeBar.setProgress(current);
            volumeBar.setVisibility(View.VISIBLE);
            
            new Handler().postDelayed(() -> volumeBar.setVisibility(View.GONE), 2500);
        }
    }

    private void showNoiseAnimation() {
        noiseView.setVisibility(View.VISIBLE);
        Bitmap bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        Random random = new Random();
        for (int x = 0; x < 100; x++) {
            for (int y = 0; y < 100; y++) {
                int c = random.nextInt(255);
                bitmap.setPixel(x, y, Color.rgb(c, c, c));
            }
        }
        noiseView.setImageBitmap(bitmap);
    }

    private void startAutoPlaylistUpdater() {
        autoUpdateHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                loadPlaylist(DEFAULT_PLAYLIST);
                autoUpdateHandler.postDelayed(this, 300000);
            }
        }, 300000);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (player != null) {
            player.release();
        }
    }
                  }
