package dev.sam.glyphengine;

// Called by the light client patched into Nothing Camera, which has the descriptor and the
// transaction numbers written out. Only add methods at the end.
interface ICameraLights {
    /** The light ID and the code in its color are the camera app's own. */
    oneway void request(IBinder session, int light, int code);
    oneway void close(IBinder session);
}
