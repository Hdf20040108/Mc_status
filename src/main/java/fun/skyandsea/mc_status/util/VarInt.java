package fun.skyandsea.mc_status.util;

import java.io.*;
import java.nio.charset.StandardCharsets;

public class VarInt {

    public static void writeVarInt(OutputStream out, int value) throws IOException {
        while ((value & ~0x7F) != 0) {
            out.write((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }

    public static int readVarInt(InputStream in) throws IOException {
        int numRead = 0;
        int result = 0;
        int read;
        do {
            read = in.read();
            if (read == -1) throw new EOFException();
            int value = (read & 0x7F);
            result |= (value << (7 * numRead));
            numRead++;
            if (numRead > 5) throw new IOException("VarInt too big");
        } while ((read & 0x80) != 0);
        return result;
    }

    public static void writeString(OutputStream out, String s) throws IOException {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    public static String readString(InputStream in) throws IOException {
        int length = readVarInt(in);
        byte[] bytes = new byte[length];
        int read = 0;
        while (read < length) {
            int r = in.read(bytes, read, length - read);
            if (r == -1) throw new EOFException();
            read += r;
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }
}

