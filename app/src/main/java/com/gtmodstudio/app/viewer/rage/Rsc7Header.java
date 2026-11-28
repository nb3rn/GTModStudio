package com.gtmodstudio.app.viewer.rage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class Rsc7Header {

    public static final int MAGIC = 0x37435352;

    public final int version;
    public final int systemFlags;
    public final int graphicsFlags;
    public final long systemSize;
    public final long graphicsSize;

    private Rsc7Header(
            int version,
            int systemFlags,
            int graphicsFlags) {

        this.version = version;
        this.systemFlags = systemFlags;
        this.graphicsFlags = graphicsFlags;
        this.systemSize = resourceSize(systemFlags);
        this.graphicsSize = resourceSize(graphicsFlags);
    }

    public static Rsc7Header parse(byte[] data)
            throws IOException {

        if (data == null || data.length < 16) {
            throw new IOException("RSC7 header is incomplete.");
        }

        ByteBuffer buffer = ByteBuffer.wrap(data)
                .order(ByteOrder.LITTLE_ENDIAN);

        int magic = buffer.getInt(0);

        if (magic != MAGIC) {
            throw new IOException("Invalid RSC7 magic.");
        }

        int version = buffer.getInt(4);
        int systemFlags = buffer.getInt(8);
        int graphicsFlags = buffer.getInt(12);

        long systemSize = resourceSize(systemFlags);
        long graphicsSize = resourceSize(graphicsFlags);

        if (systemSize <= 0 ||
                systemSize > Integer.MAX_VALUE ||
                graphicsSize > Integer.MAX_VALUE) {
            throw new IOException("Invalid RSC7 section size.");
        }

        return new Rsc7Header(
                version,
                systemFlags,
                graphicsFlags
        );
    }

    private static long resourceSize(int flags) {

        long s0 = (flags >>> 27) & 0x1L;
        long s1 = (flags >>> 26) & 0x1L;
        long s2 = (flags >>> 25) & 0x1L;
        long s3 = (flags >>> 24) & 0x1L;
        long s4 = (flags >>> 17) & 0x7FL;
        long s5 = (flags >>> 11) & 0x3FL;
        long s6 = (flags >>> 7) & 0x0FL;
        long s7 = (flags >>> 5) & 0x03L;
        long s8 = (flags >>> 4) & 0x01L;

        int shift = flags & 0x0F;
        long baseSize = 0x200L << shift;

        return baseSize * (
                s0 + (s1 << 1) + (s2 << 2) +
                (s3 << 3) + (s4 << 4) +
                (s5 << 5) + (s6 << 6) +
                (s7 << 7) + (s8 << 8)
        );
    }
}
