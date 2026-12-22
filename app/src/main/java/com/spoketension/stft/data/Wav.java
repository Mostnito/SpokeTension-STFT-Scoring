package com.spoketension.stft.data;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** 16-bit mono WAV files. */
public final class Wav {
    private static final int HEADER = 44;

    private Wav() { }

    public static void write(File file, short[] pcm, int sampleRate) throws IOException {
        int bytes = pcm.length * 2;
        ByteBuffer b = ByteBuffer.allocate(HEADER + bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put(ascii("RIFF")).putInt(HEADER - 8 + bytes).put(ascii("WAVEfmt ")).putInt(16);
        b.putShort((short) 1).putShort((short) 1);                      // PCM, mono
        b.putInt(sampleRate).putInt(sampleRate * 2).putShort((short) 2).putShort((short) 16);
        b.put(ascii("data")).putInt(bytes);
        for (short s : pcm) b.putShort(s);
        Files.write(file.toPath(), b.array());
    }

    /** Reads a file made by {@link #write}. */
    public static short[] read(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        for (int n; (n = in.read(chunk)) > 0; ) all.write(chunk, 0, n);
        ByteBuffer b = ByteBuffer.wrap(all.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        if (b.limit() < HEADER || b.getInt(0) != 0x46464952) throw new IOException("Not a WAV file");
        short[] pcm = new short[(b.limit() - HEADER) / 2];
        b.position(HEADER);
        b.asShortBuffer().get(pcm);
        return pcm;
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }
}
