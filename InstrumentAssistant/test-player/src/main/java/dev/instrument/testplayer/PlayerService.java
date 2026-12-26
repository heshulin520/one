package dev.instrument.testplayer;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.SystemClock;

public final class PlayerService extends Service {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaSession session;
    private AudioTrack audio;
    private AudioManager manager;
    private AudioFocusRequest focus;
    private boolean playing;
    private boolean resumeAfterFocus;
    private int index;
    private long positionBase;
    private long headOrigin;
    private final int trackCount = DemoTracks.TITLES.length;
    private final Bitmap[] covers = new Bitmap[trackCount];
    private final short[][] tracks = new short[trackCount][];
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            publish();
            handler.postDelayed(this, 500);
        }
    };
    private final Messenger connection = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message request) {
            if (request.what != 1 || request.replyTo == null || session == null) return;
            Message response = Message.obtain(null, 1);
            Bundle data = new Bundle();
            data.putParcelable("session", session.getSessionToken());
            response.setData(data);
            try { request.replyTo.send(response); } catch (RemoteException ignored) { }
        }
    });

    @Override public void onCreate() {
        super.onCreate();
        manager = getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes).setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS) {
                        resumeAfterFocus = false;
                        pause();
                    } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        resumeAfterFocus = playing;
                        pause();
                    } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                        if (audio != null) audio.setVolume(.2f);
                    } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                        if (audio != null) audio.setVolume(.7f);
                        if (resumeAfterFocus) { resumeAfterFocus = false; play(); }
                    }
                }, handler).build();
        session = new MediaSession(this, "LocalMusicTest");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { play(); }
            @Override public void onPause() { resumeAfterFocus = false; pause(); manager.abandonAudioFocusRequest(focus); }
            @Override public void onSkipToNext() { select((index + 1) % trackCount, playing); }
            @Override public void onSkipToPrevious() { select((index - 1 + trackCount) % trackCount, playing); }
            @Override public void onStop() { stopPlayback(); }
            @Override public void onSeekTo(long position) {
                boolean wasPlaying = playing;
                pause();
                audio.stop();
                long target = Math.max(0, Math.min(29999, position));
                int result = audio.setPlaybackHeadPosition((int) (target * DemoTracks.RATE / 1000));
                if (result != AudioTrack.SUCCESS) throw new IllegalStateException("Audio seek failed: " + result);
                // Playback-head counts are relative to the most recent stop, not the seek target.
                positionBase = target;
                headOrigin = Integer.toUnsignedLong(audio.getPlaybackHeadPosition());
                if (wasPlaying) play(); else publish();
            }
        }, handler);
        session.setActive(true);
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                "preview", getString(R.string.channel), NotificationManager.IMPORTANCE_LOW));
        // Start the required foreground notification before generating the PCM buffers.
        startForeground(1, notification());
        for (int i = 0; i < trackCount; i++) {
            covers[i] = DemoTracks.cover(i);
            tracks[i] = DemoTracks.audio(i);
        }
        publishQueue();
        select(0, false);
        handler.post(tick);
    }

    /** Exposes both demo tracks as queue neighbours so the cluster can draw side covers. */
    private void publishQueue() {
        java.util.List<MediaSession.QueueItem> queue = new java.util.ArrayList<>();
        for (int i = 0; i < covers.length; i++) {
            MediaDescription description = new MediaDescription.Builder()
                    .setMediaId("local-test-" + i)
                    .setTitle(DemoTracks.TITLES[i])
                    .setIconBitmap(covers[i])
                    .build();
            queue.add(new MediaSession.QueueItem(description, i + 1));
        }
        session.setQueue(queue);
    }

    @SuppressLint("WrongConstant") // MediaMetadata supports app-defined keys; LRC has no Android standard key.
    private void select(int next, boolean autoplay) {
        playing = false;
        if (audio != null) { audio.pause(); audio.release(); }
        index = next;
        positionBase = headOrigin = 0;
        short[] pcm = tracks[index];
        audio = new AudioTrack.Builder().setAudioAttributes(attributes)
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(DemoTracks.RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length * 2).build();
        int written = audio.write(pcm, 0, pcm.length);
        if (written != pcm.length) throw new IllegalStateException("PCM fixture did not load");
        audio.setLoopPoints(0, pcm.length, -1);
        audio.setVolume(.7f);
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-test-" + index)
                .putString(MediaMetadata.METADATA_KEY_TITLE, DemoTracks.TITLES[index])
                .putString(MediaMetadata.METADATA_KEY_ARTIST, getString(R.string.artist))
                .putLong(MediaMetadata.METADATA_KEY_DURATION, DemoTracks.SECONDS * 1000L)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, covers[index])
                .putString(DemoTracks.LRC_KEY, DemoTracks.lyrics(index)).build());
        if (autoplay) play(); else publish();
    }

    private void play() {
        if (audio == null || playing) return;
        if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        audio.play();
        playing = true;
        publish();
    }

    private void pause() {
        if (audio != null && playing) audio.pause();
        playing = false;
        publish();
    }

    private void publish() {
        if (session == null) return;
        long position = audio == null ? 0
                : (positionBase + Math.max(0, Integer.toUnsignedLong(audio.getPlaybackHeadPosition()) - headOrigin)
                        * 1000 / DemoTracks.RATE) % 30000;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SEEK_TO)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        position, playing ? 1 : 0, SystemClock.elapsedRealtime())
                .setActiveQueueItemId((long) index + 1)
                .build());
        // Update the existing foreground-service notification without requesting notification access.
        startForeground(1, notification());
    }

    private void stopPlayback() {
        handler.removeCallbacks(tick);
        pause();
        manager.abandonAudioFocusRequest(focus);
        if (audio != null) { audio.release(); audio = null; }
        if (session != null) { session.setActive(false); session.release(); session = null; }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private Notification notification() {
        PendingIntent content = PendingIntent.getActivity(this, 0, new Intent(this, PlayerActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, "preview")
                .setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(DemoTracks.TITLES[index])
                .setContentText(getString(R.string.notification_description))
                .setContentIntent(content).setOngoing(playing)
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()))
                .build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if ("next".equals(action)) select((index + 1) % trackCount, playing);
            else if ("previous".equals(action)) select((index - 1 + trackCount) % trackCount, playing);
            else if ("toggle".equals(action)) { if (playing) { pause(); manager.abandonAudioFocusRequest(focus); } else play(); }
            else if ("stop".equals(action)) stopPlayback();
            else if ("play".equals(action)) play();
        }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return connection.getBinder(); }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        resumeAfterFocus = false;
        manager.abandonAudioFocusRequest(focus);
        if (audio != null) { audio.release(); audio = null; }
        if (session != null) { session.setActive(false); session.release(); }
        for (Bitmap cover : covers) if (cover != null) cover.recycle();
        super.onDestroy();
    }
}
