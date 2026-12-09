package org.kylepitcock.legacyconnector.v1_20_1.migrate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.JOrbisAudioStream;

/**
 * 1.20.1's {@code com.mojang.blaze3d.audio.OggAudioStream}: it decoded Vorbis to a little-endian 16-bit PCM
 * {@link ByteBuffer}. 1.21.1's {@link JOrbisAudioStream} decodes the same files to float samples for the new audio
 * pipeline, so this class keeps the old byte-oriented API on top of it (the loader renames the class reference).
 */
public final class OggAudioStreamCompat implements AutoCloseable {
    private final JOrbisAudioStream stream;
    private ByteBuffer buffered;

    public OggAudioStreamCompat(InputStream input) throws IOException {
        this.stream = new JOrbisAudioStream(input);
    }

    public AudioFormat getFormat() {
        return stream.getFormat();
    }

    /** The rest of the stream as 16-bit little-endian PCM, like the 1.20.1 class. */
    public synchronized ByteBuffer readAll() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
        while (stream.readChunk(sample -> {
            float clamped = sample < -1.0f ? -1.0f : Math.min(sample, 1.0f);
            short pcm = (short) Math.round(clamped * 32767.0f);
            out.write(pcm & 0xFF);
            out.write((pcm >>> 8) & 0xFF);
        })) {
            // readChunk decodes one packet per call
        }
        return ByteBuffer.wrap(out.toByteArray());
    }

    /** Sequential reads of the PCM produced by {@link #readAll()}; null at the end. */
    public synchronized ByteBuffer read(int size) throws IOException {
        if (buffered == null) buffered = readAll();
        if (!buffered.hasRemaining()) return null;
        int n = Math.min(size, buffered.remaining());
        ByteBuffer out = buffered.slice();
        out.limit(n);
        buffered.position(buffered.position() + n);
        return out;
    }

    @Override
    public void close() throws IOException {
        stream.close();
    }
}
