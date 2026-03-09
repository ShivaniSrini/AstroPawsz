package astropaws;

import astropaws.controller.InputHandler;
import astropaws.model.AnimalSpawner;
import astropaws.model.AudioBeacon;
import astropaws.model.Cat;
import astropaws.model.Ship;
import astropaws.model.Vector2D;
import astropaws.view.GamePanel;
import astropaws.view.audio.AudioEngine;
import astropaws.view.audio.TTS;
import astropaws.view.audio.WavLoader;

public class GameController {

    // Fixed world landmarks
    private static final float WATERFALL_X = 180f;
    private static final float WATERFALL_Y = 220f;

    private static final float FIRE_X = 820f;
    private static final float FIRE_Y = 760f;

    // World layer gains
    private static final float AMBIENCE_GAIN = 0.18f;
    private static final float WATERFALL_GAIN = 0.28f;
    private static final float FIRE_GAIN = 0.22f;

    // Capture tuning
    private static final double CAPTURE_DISTANCE_PX = 200.0;
    private static final long CAPTURE_COOLDOWN_MS = 400;
    private static final long KACHING_DELAY_MS = 200;


    private long nextSpacecraftTime = 0;
    private boolean spacecraftActive = false;
    private float spacecraftX;
    private float spacecraftY;
    private float spacecraftVX;

    // Sticky precision rotation
    private static final double STICKY_ROTATION_MULTIPLIER = 0.25;

    // Distance-adaptive alignment thresholds
    private static final double ALIGN_DOT_FAR = 0.995;
    private static final double ALIGN_DOT_NEAR = 0.970;
    private static final double ALIGN_NEAR_DIST = 120.0;
    private static final double ALIGN_FAR_DIST = 600.0;

    // Range pulse
    private static final float RANGE_BOOST_PITCH = 1.10f;
    private static final float RANGE_BOOST_GAIN = 1.30f;
    private static final long RANGE_PULSE_PERIOD_MS = 650;
    private static final float RANGE_PULSE_DEPTH = 0.35f;

    // Beacon tuning
    private static final float BEACON_SIDE_PITCH_OFFSET = 0.07f;
    private static final double BEACON_BEHIND_DOT = -0.25;

    private final GamePanel gamePanel;
    private final Ship ship;
    private final InputHandler inputHandler;
    private final GameLoop gameLoop;

    private double lastAngle = 0.0;
    private double rotationAccumulator = 0.0;

    // Doppler velocity tracking
    private Vector2D lastShipPos = null;
    private long lastVelTimeMs = 0;

    private final AudioEngine audioEngine;
    private final AnimalSpawner spawner;

    // Capture input handling
    private boolean prevShootPressed = false;
    private long lastCaptureAttemptMs = 0;
    private long pendingKachingAtMs = -1;

    private boolean prevPingPressed = false;
    private long lastPingMs = 0;
    private static final long PING_COOLDOWN_MS = 700;

    // Score
    private int score = 0;

    // Range state for one-time cue
    private boolean wasInRangeLastFrame = false;

    // Spawn lifecycle tracking
    private Cat prevCat = null;
    private long spawnStartMs = 0;
    private boolean caughtThisSpawn = false;

    private int totalSpawns = 0;
    private int totalCaught = 0;
    private int totalMissed = 0;
    private long totalCatchTimeMs = 0;

    private boolean summaryPrinted = false;

    public GameController() {
        audioEngine = new AudioEngine();
        audioEngine.init();

        // Load sounds
        load("meow", "Audio/meow.wav");
        load("beacon", "Audio/beacon.wav");
        load("whoosh", "Audio/whoosh.wav");
        load("kaching", "Audio/kaching.wav");
        load("beep", "Audio/beep.wav");
        load("timeout", "Audio/timeout.wav");
        load("spacecraft", "Audio/PassingSpacecraft.wav");
        load("ambience", "Audio/ambience.wav");
        load("waterfall", "Audio/waterfall.wav");
        load("fire", "Audio/fire.wav");

        // Create sources
        audioEngine.createSource("cat", "meow", false, 0.12f);
        audioEngine.createSource("beacon", "beacon", true, 0.10f);
        audioEngine.createSource("whoosh", "whoosh", false, 1.0f);
        audioEngine.createSource("kaching", "kaching", false, 1.0f);
        audioEngine.createSource("beep", "beep", false, 0.95f);
        audioEngine.createSource("timeout", "timeout", false, 0.9f);
        audioEngine.createSource("spacecraft", "spacecraft", false, 0.35f);
        audioEngine.setLooping("spacecraft", false);
        audioEngine.createSource("ambience", "ambience", true, AMBIENCE_GAIN);
        audioEngine.createSource("waterfall", "waterfall", true, WATERFALL_GAIN);
        audioEngine.createSource("fire", "fire", true, FIRE_GAIN);

        // Looping config
        audioEngine.setLooping("cat", false);
        audioEngine.setLooping("beacon", true);
        audioEngine.setLooping("whoosh", false);
        audioEngine.setLooping("kaching", false);
        audioEngine.setLooping("beep", false);
        audioEngine.setLooping("timeout", false);
        audioEngine.setLooping("ambience", true);
        audioEngine.setLooping("waterfall", true);
        audioEngine.setLooping("fire", true);

        // Per-source OpenAL tuning
        configureAudioSources();

        // Start world audio
        audioEngine.play("ambience");
        audioEngine.play("waterfall");
        audioEngine.play("fire");

        gamePanel = new GamePanel();

        ship = new Ship(GamePanel.WIDTH / 2.0, GamePanel.HEIGHT / 2.0);
        gamePanel.setShip(ship);

        spawner = new AnimalSpawner(GamePanel.WIDTH, GamePanel.HEIGHT);

        inputHandler = new InputHandler();
        gamePanel.addKeyListener(inputHandler);

        gameLoop = new GameLoop();

        Runtime.getRuntime().addShutdownHook(new Thread(this::printSummaryStatsOnce));
    }

    private void configureAudioSources() {
        // Beacon: informative, sharper, easier to localize
        audioEngine.setSourceDistanceParams("beacon", 1.2f, 3.2f, 18.0f);
        audioEngine.setSourceCone("beacon", 70f, 180f, 0.25f);

        // Passing spacecraft should travel across map and be audible at distance
        audioEngine.setSourceDistanceParams("spacecraft", 3.0f, 1.2f, 40.0f);
        audioEngine.setSourceCone("spacecraft", 360f, 360f, 1.0f);

        // Cat ping: still spatial, but more forgiving
        audioEngine.setSourceDistanceParams("cat", 1.5f, 1.8f, 22.0f);
        audioEngine.setSourceCone("cat", 180f, 300f, 0.75f);

        // Landmark sounds: broad environmental anchors
        audioEngine.setSourceDistanceParams("waterfall", 2.5f, 1.3f, 30.0f);
        audioEngine.setSourceDistanceParams("fire", 2.0f, 1.5f, 24.0f);

        // Ambience should feel attached to the player
        audioEngine.setSourceRelative("ambience", true);
        audioEngine.setSourcePosition("ambience", 0f, 0f, 0f);
        audioEngine.setSourceDistanceParams("ambience", 3.0f, 0.0f, 3.0f);

        // UI / feedback sounds should be listener-relative
        audioEngine.setSourceRelative("beep", true);
        audioEngine.setSourcePosition("beep", 0f, 0f, 0f);

        audioEngine.setSourceRelative("whoosh", true);
        audioEngine.setSourcePosition("whoosh", 0f, 0f, 0f);

        audioEngine.setSourceRelative("kaching", true);
        audioEngine.setSourcePosition("kaching", 0f, 0f, 0f);

        audioEngine.setSourceRelative("timeout", true);
        audioEngine.setSourcePosition("timeout", 0f, 0f, 0f);
    }

    private void load(String id, String path) {
        WavLoader.WavData data = WavLoader.load(path);
        audioEngine.loadSound(id, data.pcm, data.sampleRate);
    }

    public void start() {
        gameLoop.start();
    }

    public GamePanel getGamePanel() {
        return gamePanel;
    }

    private static double dynamicAlignThreshold(double distancePx) {
        if (distancePx <= ALIGN_NEAR_DIST) return ALIGN_DOT_NEAR;
        if (distancePx >= ALIGN_FAR_DIST) return ALIGN_DOT_FAR;

        double t = (distancePx - ALIGN_NEAR_DIST) / (ALIGN_FAR_DIST - ALIGN_NEAR_DIST);
        return ALIGN_DOT_NEAR + (ALIGN_DOT_FAR - ALIGN_DOT_NEAR) * t;
    }

    private void printSummaryStatsOnce() {
        if (summaryPrinted) return;
        summaryPrinted = true;

        int activeUnresolved = (prevCat != null && !caughtThisSpawn) ? 1 : 0;
        int resolved = totalCaught + totalMissed;

        System.out.println("========== AstroPaws Stats ==========");
        System.out.println("Total spawns: " + totalSpawns);
        System.out.println("Caught: " + totalCaught);
        System.out.println("Missed (timed out): " + totalMissed);
        System.out.println("Unresolved at shutdown: " + activeUnresolved);

        if (resolved > 0) {
            double catchRate = 100.0 * totalCaught / resolved;
            System.out.printf("Catch rate (resolved only): %.1f%%%n", catchRate);
        } else {
            System.out.println("Catch rate (resolved only): N/A");
        }

        if (totalSpawns > 0) {
            double overallCatchRate = 100.0 * totalCaught / totalSpawns;
            System.out.printf("Catch rate (all spawns): %.1f%%%n", overallCatchRate);
        } else {
            System.out.println("Catch rate (all spawns): N/A");
        }

        if (totalCaught > 0) {
            double avgSec = (totalCatchTimeMs / 1000.0) / totalCaught;
            System.out.printf("Avg time to catch: %.2f seconds%n", avgSec);
        } else {
            System.out.println("Avg time to catch: N/A");
        }

        System.out.println("Score: " + score);
        System.out.println("=====================================");
    }
    private void updateBeaconAudio(AudioBeacon beacon, Vector2D forward, long nowMs) {
        double dx = beacon.getPosition().x - ship.getPosition().x;
        double dy = beacon.getPosition().y - ship.getPosition().y;
        double distance = Math.sqrt(dx * dx + dy * dy);

        double toCatX = 0.0;
        double toCatY = 0.0;
        if (distance > 0.0) {
            toCatX = dx / distance;
            toCatY = dy / distance;
        }

        double dot = forward.x * toCatX + forward.y * toCatY;
        double cross = forward.x * toCatY - forward.y * toCatX;

        double alignThreshold = dynamicAlignThreshold(distance);
        boolean alignedNow = dot > alignThreshold;
        boolean inRangeNow = distance <= CAPTURE_DISTANCE_PX;
        boolean behindPlayer = dot < BEACON_BEHIND_DOT;
        boolean targetIsLeft = cross > 0.0;

        // Update spatial positions
        audioEngine.setSourcePosition("cat",
                (float) beacon.getPosition().x, 0f, (float) beacon.getPosition().y);
        audioEngine.setSourcePosition("beacon",
                (float) beacon.getPosition().x, 0f, (float) beacon.getPosition().y);

        audioEngine.setSourceVelocity("cat", 0f, 0f, 0f);
        audioEngine.setSourceVelocity("beacon", 0f, 0f, 0f);

        // Aim beacon cone toward player
        float dirX = (float) (ship.getPosition().x - beacon.getPosition().x);
        float dirZ = (float) (ship.getPosition().y - beacon.getPosition().y);
        float dirLen = (float) Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (dirLen > 0.0001f) {
            dirX /= dirLen;
            dirZ /= dirLen;
            audioEngine.setSourceDirection("beacon", dirX, 0f, dirZ);
        }

        // One-time range entry cue
        if (inRangeNow && !wasInRangeLastFrame) {
            audioEngine.playFromStart("beep");
        }
        wasInRangeLastFrame = inRangeNow;

        // Alignment and distance blending
        float alignment01 = (float) Math.max(0.0, Math.min(1.0, (dot + 0.2) / 1.2));
        float distance01 = (float) Math.max(0.0, Math.min(1.0, 1.0 - (distance / 900.0)));

        float pitch = 0.72f + 0.42f * alignment01 + 0.16f * distance01;
        float gain = 0.05f + 0.08f * alignment01 + 0.07f * distance01;

        // Subtle left/right cue
        if (Math.abs(cross) > 0.08) {
            pitch += targetIsLeft ? -BEACON_SIDE_PITCH_OFFSET : BEACON_SIDE_PITCH_OFFSET;
        }

        // Make behind-you state more obvious
        if (behindPlayer) {
            gain *= 0.72f;
            pitch *= 0.92f;
        }

        // In-range pulse
        if (inRangeNow) {
            double phase = (nowMs % RANGE_PULSE_PERIOD_MS) / (double) RANGE_PULSE_PERIOD_MS;
            double pulse01 = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * phase);
            float pulseFactor = (float) ((1.0 - RANGE_PULSE_DEPTH) + RANGE_PULSE_DEPTH * pulse01);

            gain *= RANGE_BOOST_GAIN * pulseFactor;
            pitch *= RANGE_BOOST_PITCH;
        }

        // Sweeten perfect-ish alignment
        if (alignedNow) {
            gain *= 1.15f;
            pitch *= 1.03f;
        }

        audioEngine.setSourcePitch("beacon", pitch);
        audioEngine.setSourceGain("beacon", gain);

        // Debug visuals
        gamePanel.setDebugData(beacon.getPosition().x, beacon.getPosition().y, dot);

        // Optional reorientation cue
        if (rotationAccumulator > Math.toRadians(10.0) && alignedNow) {
            audioEngine.playFromStart("cat");
            rotationAccumulator = 0.0;
        }
    }

    private class GameLoop extends Thread {

        private static final int FPS = 60;
        private static final long FRAME_TIME_MS = 1000L / FPS;

        @Override
        public void run() {
            long lastTime = System.currentTimeMillis();

            while (true) {
                long now = System.currentTimeMillis();

                if (now - lastTime >= FRAME_TIME_MS) {
                    update();
                    gamePanel.repaint();
                    lastTime = now;
                }

                try {
                    Thread.sleep(1);
                } catch (InterruptedException ignored) {
                }
            }
        }

        private void update() {
            long nowMs = System.currentTimeMillis();

            // Delayed kaching
            if (pendingKachingAtMs > 0 && nowMs >= pendingKachingAtMs) {
                audioEngine.playFromStart("kaching");
                pendingKachingAtMs = -1;
            }

            // Fixed landmarks
            audioEngine.setSourcePosition("waterfall", WATERFALL_X, 0f, WATERFALL_Y);
            audioEngine.setSourceVelocity("waterfall", 0f, 0f, 0f);

            audioEngine.setSourcePosition("fire", FIRE_X, 0f, FIRE_Y);
            audioEngine.setSourceVelocity("fire", 0f, 0f, 0f);

            // Relative ambience stays centered on player/listener space
            audioEngine.setSourcePosition("ambience", 0f, 0f, 0f);
            audioEngine.setSourceVelocity("ambience", 0f, 0f, 0f);

            // Random spacecraft pass every 15–25 seconds
            if (System.currentTimeMillis() > nextSpacecraftTime && !spacecraftActive) {

                spacecraftActive = true;

                spacecraftX = -200f;
                spacecraftY = (float) (Math.random() * GamePanel.HEIGHT);

                spacecraftVX = 180f; // pixels per second

                audioEngine.setSourcePosition("spacecraft", spacecraftX, 0f, spacecraftY);
                audioEngine.playFromStart("spacecraft");

                nextSpacecraftTime = System.currentTimeMillis() + 15000 + (long)(Math.random() * 10000);
            }

            if (spacecraftActive) {

                spacecraftX += spacecraftVX * (1.0 / 60.0);

                audioEngine.setSourcePosition("spacecraft", spacecraftX, 0f, spacecraftY);
                audioEngine.setSourceVelocity("spacecraft", spacecraftVX, 0f, 0f);

                if (spacecraftX > GamePanel.WIDTH + 200) {
                    spacecraftActive = false;
                    audioEngine.stop("spacecraft");
                }
            }


            // Spawn/update target
            spawner.update();
            Cat cat = spawner.getCat();
            AudioBeacon beacon = spawner.getBeacon();
            gamePanel.setCat(cat);

            boolean hasTarget = (cat != null && beacon != null);

            // Spawn stats
            if (prevCat == null && cat != null) {
                totalSpawns++;
                spawnStartMs = nowMs;
                caughtThisSpawn = false;
            }
            if (prevCat != null && cat == null) {
                if (!caughtThisSpawn) {
                    totalMissed++;
                    audioEngine.playFromStart("timeout");
                }
            }
            prevCat = cat;

            if (!hasTarget) {
                if (audioEngine.isPlaying("beacon")) {
                    audioEngine.stop("beacon");
                }
                lastShipPos = null;
                lastVelTimeMs = 0;
                prevShootPressed = inputHandler.isShootPressed();
                wasInRangeLastFrame = false;
            } else {
                boolean pingPressed = inputHandler.isPingPressed();
                boolean pingJustPressed = pingPressed && !prevPingPressed;
                prevPingPressed = pingPressed;

                if (pingJustPressed && (nowMs - lastPingMs) >= PING_COOLDOWN_MS) {
                    lastPingMs = nowMs;
                    audioEngine.playFromStart("cat");
                }

                if (!audioEngine.isPlaying("beacon")) {
                    audioEngine.play("beacon");
                }
            }

            // Pre-rotation alignment check for sticky turn assist
            boolean alignedForSticky = false;

            if (hasTarget) {
                double dx0 = beacon.getPosition().x - ship.getPosition().x;
                double dy0 = beacon.getPosition().y - ship.getPosition().y;
                double dist0 = Math.sqrt(dx0 * dx0 + dy0 * dy0);

                double toCatX0 = dx0;
                double toCatY0 = dy0;
                if (dist0 > 0.0) {
                    toCatX0 /= dist0;
                    toCatY0 /= dist0;
                }

                Vector2D forward0 = ship.getForwardVector();
                double dot0 = forward0.x * toCatX0 + forward0.y * toCatY0;

                double alignThreshold0 = dynamicAlignThreshold(dist0);
                alignedForSticky = dot0 > alignThreshold0;
            }

            // Inputs
            boolean leftPressed = inputHandler.isLeftPressed();
            boolean rightPressed = inputHandler.isRightPressed();

            if (hasTarget && alignedForSticky) {
                if (leftPressed) ship.rotateLeft(STICKY_ROTATION_MULTIPLIER);
                if (rightPressed) ship.rotateRight(STICKY_ROTATION_MULTIPLIER);
            } else {
                if (leftPressed) ship.rotateLeft();
                if (rightPressed) ship.rotateRight();
            }

            if (inputHandler.isThrustPressed()) {
                ship.thrust();
            }

            ship.update(GamePanel.WIDTH, GamePanel.HEIGHT);

            // Rotation accumulator
            double currentAngle = ship.getAngle();
            double delta = Math.abs(currentAngle - lastAngle);
            if (delta > Math.PI) delta = (2.0 * Math.PI) - delta;
            rotationAccumulator += delta;
            lastAngle = currentAngle;

            // Listener velocity for Doppler
            if (lastShipPos == null) {
                lastShipPos = ship.getPosition().copy();
                lastVelTimeMs = nowMs;
                audioEngine.setListenerVelocity(0f, 0f, 0f);
            } else {
                long dtMs = nowMs - lastVelTimeMs;
                if (dtMs <= 0) dtMs = 1;

                double dt = dtMs / 1000.0;
                double vx = (ship.getPosition().x - lastShipPos.x) / dt;
                double vy = (ship.getPosition().y - lastShipPos.y) / dt;

                audioEngine.setListenerVelocity((float) vx, 0f, (float) vy);

                lastShipPos.x = ship.getPosition().x;
                lastShipPos.y = ship.getPosition().y;
                lastVelTimeMs = nowMs;
            }

            // Listener transform
            Vector2D forward = ship.getForwardVector();
            audioEngine.setListenerPosition((float) ship.getPosition().x, 0f, (float) ship.getPosition().y);
            audioEngine.setListenerOrientation((float) forward.x, 0f, (float) forward.y, 0f, 1f, 0f);

            if (!hasTarget) return;

            // Beacon audio update
            updateBeaconAudio(beacon, forward, nowMs);

            // Capture on SPACE
            boolean shootPressed = inputHandler.isShootPressed();
            boolean shootJustPressed = shootPressed && !prevShootPressed;
            prevShootPressed = shootPressed;

            if (shootJustPressed && (nowMs - lastCaptureAttemptMs) >= CAPTURE_COOLDOWN_MS) {
                lastCaptureAttemptMs = nowMs;

                double dx = beacon.getPosition().x - ship.getPosition().x;
                double dy = beacon.getPosition().y - ship.getPosition().y;
                double distance = Math.sqrt(dx * dx + dy * dy);

                double toCatX = 0.0;
                double toCatY = 0.0;
                if (distance > 0.0) {
                    toCatX = dx / distance;
                    toCatY = dy / distance;
                }

                double dot = forward.x * toCatX + forward.y * toCatY;
                double alignThreshold = dynamicAlignThreshold(distance);

                boolean alignedNow = dot > alignThreshold;
                boolean closeEnough = distance <= CAPTURE_DISTANCE_PX;

                // Always feedback
                audioEngine.playFromStart("whoosh");

                if (alignedNow && closeEnough && !caughtThisSpawn) {
                    caughtThisSpawn = true;

                    pendingKachingAtMs = nowMs + KACHING_DELAY_MS;

                    totalCaught++;
                    totalCatchTimeMs += (nowMs - spawnStartMs);

                    score++;
                    System.out.println("Captured! Score=" + score);
                    TTS.speak("score " + score);

                    spawner.despawnNow();
                } else {
                    System.out.println("Missed capture: aligned=" + alignedNow
                            + " inRange=" + closeEnough
                            + " dot=" + dot
                            + " dist=" + distance
                            + " threshold=" + alignThreshold);
                }
            }
        }
    }
}