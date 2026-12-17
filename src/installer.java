package com.cv.Chuzzle2;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

final class installer implements importer.source {
    private final DataInputStream input;
    private final Map<String, Integer> offsets = new HashMap<>();
    private int position;
    private int previous = -1;
    private boolean compressed;
    private byte[] packed;

    installer(InputStream stream) throws IOException {
        input = new DataInputStream(new BufferedInputStream(stream, 65536));
        byte[] sector = new byte[512];
        for (int i = 0; i < 32768; i++) {
            input.mark(512);
            input.readFully(sector);
            ByteBuffer header = ByteBuffer.wrap(sector).order(ByteOrder.LITTLE_ENDIAN);
            // NSIS places its first header on a sector boundary.
            if (header.getInt(4) != 0xdeadbeef || header.getInt(8) != 0x6c6c754e
                    || header.getInt(12) != 0x74666f73 || header.getInt(16) != 0x74736e49) continue;
            int size = header.getInt(20);
            if (size < 40 || size > 4194304) break;
            input.reset();
            input.readFully(sector, 0, 28);
            byte[] data = new byte[size];
            try (DataInputStream block = new DataInputStream(readblock(4194304))) {
                block.readFully(data);
                if (block.read() != -1) throw unsupported();
            }
            parse(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN));
            packed = null;
            return;
        }
        throw unsupported();
    }

    private static IOException unsupported() {
        return new IOException("Unsupported installer. Select the installed game folder instead");
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private static String string(ByteBuffer data, int index) throws IOException {
        int start = data.getInt(28);
        int end = data.getInt(36);
        if (start < 0 || end > data.limit() || index < 0 || index >= (end - start) / 2) throw unsupported();
        StringBuilder result = new StringBuilder();
        for (int i = start + index * 2; i + 1 < end && result.length() <= 512; i += 2) {
            char c = data.getChar(i);
            if (c == 0) return result.toString().replace('\\', '/');
            result.append(c);
        }
        throw unsupported();
    }

    private void parse(ByteBuffer data) throws IOException {
        int start = data.getInt(20);
        int count = data.getInt(24);
        if (start < 0 || count < 1 || count > 32768 || start + 28L * count > data.limit()) throw unsupported();
        String directory = "";
        for (int i = 0; i < count; i++) {
            int entry = start + 28 * i;
            int command = data.getInt(entry);
            // Read SetOutPath and File records without executing the installer.
            if (command == 11 && data.getInt(entry + 8) != 0) {
                String path = string(data, data.getInt(entry + 4));
                if (path.startsWith("\003\u8095") || path.startsWith("\003\u809f")) path = path.substring(2);
                if (path.startsWith("/")) path = path.substring(1);
                directory = path.isEmpty() ? "" : path + "/";
            } else if (command == 20) {
                String name = directory + string(data, data.getInt(entry + 8));
                int offset = data.getInt(entry + 12);
                if (offset < 0 || offsets.put(name, offset) != null) throw unsupported();
            }
        }
    }

    public Collection<String> paths() {
        List<String> names = new ArrayList<>(offsets.keySet());
        names.sort((a, b) -> Integer.compare(offsets.get(a), offsets.get(b)));
        return names;
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private InputStream readblock(int limit) throws IOException {
        int marker = Integer.reverseBytes(input.readInt());
        int length = marker & Integer.MAX_VALUE;
        if (length > limit) throw unsupported();
        compressed = marker < 0;
        packed = new byte[length];
        input.readFully(packed);
        return unpack();
    }

    private InputStream unpack() {
        ByteArrayInputStream bytes = new ByteArrayInputStream(packed);
        if (!compressed) return bytes;
        return new InflaterInputStream(bytes, new Inflater(true), 32768) {
            @Override public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    inf.end();
                }
            }
        };
    }

    public InputStream open(String path) throws IOException {
        int offset = offsets.get(path);
        if (offset == previous) return unpack();
        if (offset < position) throw unsupported();
        while (position < offset) {
            int skipped = input.skipBytes(offset - position);
            if (skipped == 0) {
                input.readByte();
                skipped = 1;
            }
            position += skipped;
        }
        InputStream block = readblock(67108864);
        previous = offset;
        position += packed.length + 4;
        return block;
    }
}
