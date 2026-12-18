package ai.ibiko.chat.ui;

import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

import ai.ibiko.R;

/** Plays one local video or audio file. The player is released when the screen closes. */
public final class MediaPlayActivity extends AppCompatActivity {
    public static final String EXTRA_PATH = "path";
    public static final String EXTRA_VIDEO = "video";
    /** A name for the person, never the file's storage name. */
    public static final String EXTRA_TITLE = "title";

    /** One sound at a time: when Ibiko starts to speak, the recording pauses. */
    private final ai.ibiko.voice.AudioGate.Owner gate = () -> runOnUiThread(() -> {
        MediaPlayer a = MediaPlayActivity.this.audio;
        VideoView v = MediaPlayActivity.this.video;
        if (a != null && a.isPlaying()) {
            a.pause();
        }
        if (v != null && v.isPlaying()) {
            v.pause();
        }
    });
    private VideoView video;
    private MediaPlayer audio;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_media_play);
        Ui.fitInsets(((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0)); // below the status bar, above the navigation bar
        TextView back = findViewById(R.id.media_back);
        if (back != null) {
            back.setOnClickListener(v -> finish());
        }
        String path = getIntent().getStringExtra(EXTRA_PATH);
        File file = new File(path == null ? "" : path);
        boolean videoFile = getIntent().getBooleanExtra(EXTRA_VIDEO, true);
        TextView title = findViewById(R.id.media_title);
        String given = getIntent().getStringExtra(EXTRA_TITLE);
        String name = given == null || given.trim().isEmpty() ? (videoFile ? "Video" : "Audio") : given.trim();
        if (title != null) {
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setText(name);
        }
        if (!file.isFile()) {
            if (title != null) {
                title.setText("That file is not on this device.");
            }
            return;
        }
        Uri uri = Uri.fromFile(file); // played here, never handed to another app
        if (videoFile) {
            video = findViewById(R.id.media_video);
            if (video != null) {
                video.setVisibility(android.view.View.VISIBLE);
                video.setVideoURI(uri);
                video.setOnPreparedListener(mp -> {
                    mp.setLooping(false);
                    ai.ibiko.voice.AudioGate.take(gate);
                    video.start();
                });
            }
        } else {
            TextView play = findViewById(R.id.media_play);
            if (play != null) {
                play.setVisibility(android.view.View.VISIBLE);
                play.setOnClickListener(v -> toggleAudio(uri, play));
            }
        }
    }

    private void toggleAudio(Uri uri, TextView play) {
        try {
            if (audio != null && audio.isPlaying()) {
                audio.pause();
                play.setText("Play");
                return;
            }
            if (audio == null) {
                audio = new MediaPlayer();
                audio.setDataSource(this, uri);
                audio.prepare();
            }
            ai.ibiko.voice.AudioGate.take(gate); // a reply being read stops first
            audio.start();
            play.setText("Pause");
        } catch (Exception failed) {
            if (audio != null && !audio.isPlaying()) {
                audio.release(); // a player that never got ready is not tried again half-made
                audio = null;
            }
            play.setText("This audio file could not be played.");
        }
    }

    @Override
    protected void onDestroy() {
        ai.ibiko.voice.AudioGate.leave(gate);
        if (video != null) {
            video.stopPlayback();
        }
        if (audio != null) {
            audio.release();
            audio = null;
        }
        super.onDestroy();
    }
}
