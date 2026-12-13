package id.my.sbmedia.stormpassage;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/**
 * Audio prosedural native (AudioTrack): angin, hujan, dengung mesin,
 * guntur tertunda sesudah kilat. Tanpa berkas audio.
 */
public final class AudioEngine {
    private AudioTrack track = null;
    private Thread thread = null;
    private volatile boolean running = false;
    public volatile boolean enabled = true;
    public volatile double throttle = 0, speed = 0, storm = 0;
    private volatile double thunderDelaySamples = -1;
    private volatile double thunderStrength = 0.7;

    private static final int SAMPLE_RATE = 22050;

    public void start() {
        if (running) return;
        try {
            int minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build())
                    .setBufferSizeInBytes(Math.max(minBuf, 8192))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            running = true;
            track.play();
            thread = new Thread(this::loop, "storm-audio");
            thread.setDaemon(true);
            thread.start();
        } catch (Exception e) {
            running = false;
            track = null;
        }
    }

    public void stop() {
        running = false;
        if (thread != null) {
            try { thread.join(400); } catch (InterruptedException ignored) {}
            thread = null;
        }
        if (track != null) {
            try {
                track.pause();
                track.flush();
                track.release();
            } catch (Exception ignored) {}
            track = null;
        }
    }

    public void thunder(double delaySec, double strength) {
        thunderDelaySamples = delaySec * SAMPLE_RATE;
        thunderStrength = strength;
    }

    private void loop() {
        short[] buf = new short[1024];
        double windLp = 0, rainPrev = 0, thunderLp = 0;
        double phase = 0, t = 0;
        long rng = 0x2545F4914F6CDD1DL;
        double thunderEnv = 0;
        while (running) {
            for (int i = 0; i < buf.length; i++) {
                // xorshift noise
                rng ^= rng << 13;
                rng ^= rng >>> 7;
                rng ^= rng << 17;
                double white = ((rng >>> 40) / 8388608.0) - 1.0;
                t += 1.0 / SAMPLE_RATE;

                double windGain = 0.16 + 0.10 * Math.sin(t * 0.37)
                        + 0.06 * Math.sin(t * 1.13) + storm * 0.08;
                windLp += 0.045 * (white - windLp);
                double wind = windLp * windGain * 2.2;

                double rainHp = white - rainPrev;
                rainPrev = white;
                double rain = rainHp * 0.045;

                double freq = 38 + Math.abs(throttle) * 58 + Math.abs(speed) * 0.7;
                phase += Rules.TAU * freq / SAMPLE_RATE;
                double engine = (Math.sin(phase) * 0.6 + Math.sin(phase * 2.02) * 0.25)
                        * (0.02 + Math.abs(throttle) * 0.075);

                if (thunderDelaySamples > 0) {
                    thunderDelaySamples--;
                    if (thunderDelaySamples <= 0) thunderEnv = 1;
                }
                double thunder = 0;
                if (thunderEnv > 0.001) {
                    thunderLp += 0.012 * (white - thunderLp);
                    thunder = thunderLp * thunderEnv * thunderStrength * 1.5;
                    thunderEnv *= Math.exp(-1.0 / (SAMPLE_RATE * 1.6));
                }

                double sample = enabled ? (wind + rain + engine + thunder) : 0;
                sample = Math.max(-0.92, Math.min(0.92, sample));
                buf[i] = (short) (sample * 32767);
            }
            if (track != null) {
                int written = track.write(buf, 0, buf.length);
                if (written < 0) break;
            }
        }
    }
}
