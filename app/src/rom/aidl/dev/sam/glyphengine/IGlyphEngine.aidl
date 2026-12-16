package dev.sam.glyphengine;

// Private same-ROM interface. No file, mode, register or unrestricted command API.
interface IGlyphEngine {
    int protocol();
    boolean acquire(IBinder lease);
    boolean frame(IBinder lease, in int[36] channels, int level);
    boolean release(IBinder lease);
    boolean recoverIdle();
}
