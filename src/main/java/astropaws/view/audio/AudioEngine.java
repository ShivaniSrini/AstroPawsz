package astropaws.view.audio;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.system.MemoryUtil;

import java.nio.ShortBuffer;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.AL11.alSpeedOfSound;
import static org.lwjgl.openal.ALC10.*;

public class AudioEngine {

    private long device;
    private long context;

    // Scale pixels -> OpenAL world units
    // 100 px = 1 world unit
    private static final float WORLD_SCALE = 0.01f;

    private final Map<String, Integer> buffers = new HashMap<>();
    private final Map<String, Integer> sources = new HashMap<>();

    public void init() {
        device = alcOpenDevice((CharSequence) null);
        if (device == MemoryUtil.NULL) {
            throw new IllegalStateException("Failed to open OpenAL device");
        }

        context = alcCreateContext(device, (int[]) null);
        if (context == MemoryUtil.NULL) {
            alcCloseDevice(device);
            throw new IllegalStateException("Failed to create OpenAL context");
        }

        alcMakeContextCurrent(context);
        AL.createCapabilities(ALC.createCapabilities(device));

        // Better distance readability for blind-first play
        alDistanceModel(AL_INVERSE_DISTANCE_CLAMPED);

        // Doppler
        alDopplerFactor(1.0f);
        alSpeedOfSound(343.3f);

        // Listener defaults
        setListenerPosition(0f, 0f, 0f);
        setListenerVelocity(0f, 0f, 0f);
        setListenerOrientation(0f, 0f, -1f, 0f, 1f, 0f);

        System.out.println("OpenAL initialized successfully");
    }

    // ---------- LISTENER ----------

    public void setListenerPosition(float x, float y, float z) {
        alListener3f(AL_POSITION, x * WORLD_SCALE, y * WORLD_SCALE, z * WORLD_SCALE);
    }

    public void setListenerVelocity(float x, float y, float z) {
        alListener3f(AL_VELOCITY, x * WORLD_SCALE, y * WORLD_SCALE, z * WORLD_SCALE);
    }

    public void setListenerOrientation(
            float atX, float atY, float atZ,
            float upX, float upY, float upZ
    ) {
        alListenerfv(AL_ORIENTATION, new float[]{
                atX, atY, atZ,
                upX, upY, upZ
        });
    }

    // ---------- BUFFERS ----------

    public void loadSound(String bufferId, ShortBuffer pcmData, int sampleRate) {
        int buffer = alGenBuffers();
        alBufferData(buffer, AL_FORMAT_MONO16, pcmData, sampleRate);
        buffers.put(bufferId, buffer);
    }

    // ---------- SOURCES ----------

    public void createSource(String sourceId, String bufferId, boolean looping, float gain) {
        Integer buffer = buffers.get(bufferId);
        if (buffer == null) {
            throw new IllegalArgumentException("Unknown buffer ID: " + bufferId);
        }

        int source = alGenSources();

        alSourcei(source, AL_BUFFER, buffer);
        alSourcei(source, AL_LOOPING, looping ? AL_TRUE : AL_FALSE);
        alSourcef(source, AL_GAIN, gain);
        alSourcef(source, AL_PITCH, 1.0f);

        // Reasonable defaults; override per source as needed
        alSourcef(source, AL_REFERENCE_DISTANCE, 1.0f);
        alSourcef(source, AL_ROLLOFF_FACTOR, 2.5f);
        alSourcef(source, AL_MAX_DISTANCE, 20.0f);

        // Omni by default
        alSourcef(source, AL_CONE_INNER_ANGLE, 360f);
        alSourcef(source, AL_CONE_OUTER_ANGLE, 360f);
        alSourcef(source, AL_CONE_OUTER_GAIN, 1.0f);

        // World-space by default
        alSourcei(source, AL_SOURCE_RELATIVE, AL_FALSE);

        alSource3f(source, AL_POSITION, 0f, 0f, 0f);
        alSource3f(source, AL_VELOCITY, 0f, 0f, 0f);
        alSource3f(source, AL_DIRECTION, 0f, 0f, -1f);

        sources.put(sourceId, source);
    }

    public void setSourceRelative(String sourceId, boolean relative) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSourcei(source, AL_SOURCE_RELATIVE, relative ? AL_TRUE : AL_FALSE);
        }
    }

    public void setSourceDistanceParams(String sourceId, float referenceDistance, float rolloff, float maxDistance) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSourcef(source, AL_REFERENCE_DISTANCE, referenceDistance);
            alSourcef(source, AL_ROLLOFF_FACTOR, rolloff);
            alSourcef(source, AL_MAX_DISTANCE, maxDistance);
        }
    }

    public void setSourceCone(String sourceId, float innerAngleDeg, float outerAngleDeg, float outerGain) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSourcef(source, AL_CONE_INNER_ANGLE, innerAngleDeg);
            alSourcef(source, AL_CONE_OUTER_ANGLE, outerAngleDeg);
            alSourcef(source, AL_CONE_OUTER_GAIN, outerGain);
        }
    }

    public void setSourceDirection(String sourceId, float x, float y, float z) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSource3f(source, AL_DIRECTION, x, y, z);
        }
    }

    public void play(String sourceId) {
        Integer source = sources.get(sourceId);
        if (source == null) return;

        int state = alGetSourcei(source, AL_SOURCE_STATE);
        if (state != AL_PLAYING) {
            alSourcePlay(source);
        }
    }

    public void playFromStart(String sourceId) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSourceStop(source);
            alSourceRewind(source);
            alSourcePlay(source);
        }
    }

    public void stop(String sourceId) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSourceStop(source);
        }
    }

    public boolean isPlaying(String sourceId) {
        Integer source = sources.get(sourceId);
        if (source == null) return false;
        return alGetSourcei(source, AL_SOURCE_STATE) == AL_PLAYING;
    }

    public void setSourcePosition(String sourceId, float x, float y, float z) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSource3f(source,
                    AL_POSITION,
                    x * WORLD_SCALE,
                    y * WORLD_SCALE,
                    z * WORLD_SCALE
            );
        }
    }

    public void setSourceVelocity(String sourceId, float x, float y, float z) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSource3f(source,
                    AL_VELOCITY,
                    x * WORLD_SCALE,
                    y * WORLD_SCALE,
                    z * WORLD_SCALE
            );
        }
    }

    public void setSourcePitch(String sourceId, float pitch) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSourcef(source, AL_PITCH, pitch);
        }
    }

    public void setSourceGain(String sourceId, float gain) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSourcef(source, AL_GAIN, gain);
        }
    }

    public void setLooping(String sourceId, boolean loop) {
        Integer source = sources.get(sourceId);
        if (source != null) {
            alSourcei(source, AL_LOOPING, loop ? AL_TRUE : AL_FALSE);
        }
    }

    public void cleanup() {
        for (int source : sources.values()) {
            alDeleteSources(source);
        }
        for (int buffer : buffers.values()) {
            alDeleteBuffers(buffer);
        }

        if (context != MemoryUtil.NULL) {
            alcDestroyContext(context);
        }
        if (device != MemoryUtil.NULL) {
            alcCloseDevice(device);
        }
    }
}