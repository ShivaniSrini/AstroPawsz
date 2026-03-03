package astropaws;

import astropaws.controller.InputHandler;
import astropaws.model.AnimalSpawner;
import astropaws.model.AudioBeacon;
import astropaws.model.Cat;
import astropaws.model.Ship;
import astropaws.model.Vector2D;
import astropaws.view.GamePanel;
import astropaws.view.audio.AudioEngine;
import astropaws.view.audio.WavLoader;

public class GameController {

    // Capture tuning
    private static final double CAPTURE_DISTANCE_PX = 200.0;
    private static final long CAPTURE_COOLDOWN_MS = 400;
    private static final long KACHING_DELAY_MS = 200;

    // Sticky precision rotation
    private static final double STICKY_ROTATION_MULTIPLIER = 0.25;

    // Distance-adaptive alignment thresholds:
    // Far away = strict, close = forgiving
    private static final double ALIGN_DOT_FAR = 0.995;
    private static final double ALIGN_DOT_NEAR = 0.970;
    private static final double ALIGN_NEAR_DIST = 120.0;
    private static final double ALIGN_FAR_DIST = 600.0;

    // Range feedback tuning
    private static final float RANGE_BOOST_PITCH = 1.12f;
    private static final float RANGE_BOOST_GAIN = 1.35f;
    private static final long RANGE_PULSE_PERIOD_MS = 650;
    private static final float RANGE_PULSE_DEPTH = 0.35f;

    // Background ambience
    private static final float AMBIENCE_GAIN = 0.30f;

    // Beacon ducking when beep plays (helps beep cut through)
    private static final long BEACON_DUCK_DURATION_MS = 220;
    private long beaconDuckUntilMs = 0;

    private final GamePanel gamePanel;
    private final Ship ship;
    private final InputHandler inputHandler;
    private final GameLoop gameLoop;

    private double lastAngle = 0.0;
    private double rotationAccumulator = 0.0;

    private Vector2D lastShipPos = null;
    private long lastVelTimeMs = 0;

    private final AudioEngine audioEngine;
    private final AnimalSpawner spawner;

    private boolean prevShootPressed = false;
    private long lastCaptureAttemptMs = 0;
    private long pendingKachingAtMs = -1;

    private int score = 0;

    // Range state for one-time cue
    private boolean wasInRangeLastFrame = false;

    // --- Stats tracking ---
    private boolean prevHasTarget = false;
    private long spawnStartMs = -1;

    private int totalSpawns = 0;
    private int totalCaught = 0;
    private int totalMissed = 0;

    private long totalFindTimeMs = 0; // sum of (catchTime - spawnTime) for caught only

    // Used to distinguish despawn-by-time vs despawn-by-capture
    private boolean despawnedByCapture = false;

    public GameController() {
        audioEngine = new AudioEngine();
        audioEngine.init();

        // Core sounds
        WavLoader.WavData meow = WavLoader.load("Audio/meow.wav");
        audioEngine.loadSound("meow", meow.pcm, meow.sampleRate);

        WavLoader.WavData beacon = WavLoader.load("Audio/beacon.wav");
        audioEngine.loadSound("beacon", beacon.pcm, beacon.sampleRate);

        WavLoader.WavData whoosh = WavLoader.load("Audio/whoosh.wav");
        audioEngine.loadSound("whoosh", whoosh.pcm, whoosh.sampleRate);

        WavLoader.WavData kaching = WavLoader.load("Audio/kaching.wav");
        audioEngine.loadSound("kaching", kaching.pcm, kaching.sampleRate);

        // Range crossing beep
        WavLoader.WavData beep = WavLoader.load("Audio/beep.wav");
        audioEngine.loadSound("beep", beep.pcm, beep.sampleRate);

        // Missed/despawn sound (battery dying)
        // Put this file at: src/main/resources/Audio/battery_dying.wav
        WavLoader.WavData battery = WavLoader.load("Audio/battery_dying.wav");
        audioEngine.loadSound("battery", battery.pcm, battery.sampleRate);

        // Background ambience
        // Put this file at: src/main/resources/Audio/space_ambience.wav
        WavLoader.WavData ambience = WavLoader.load("Audio/space_ambience.wav");
        audioEngine.loadSound("ambience", ambience.pcm, ambience.sampleRate);

        // Sources
        audioEngine.createSource("cat", "meow", false, 0.08f);
        audioEngine.setLooping("cat", false);

        audioEngine.createSource("beacon", "beacon", true, 0.08f);
        audioEngine.setLooping("beacon", true);

        audioEngine.createSource("whoosh", "whoosh", false, 1.0f);
        audioEngine.setLooping("whoosh", false);

        audioEngine.createSource("kaching", "kaching", false, 1.0f);
        audioEngine.setLooping("kaching", false);

        audioEngine.createSource("beep", "beep", false, 0.9f);
        audioEngine.setLooping("beep", false);
        audioEngine.setSourcePitch("beep", 1.12f); // slightly higher so it stands out

        audioEngine.createSource("battery", "battery", false, 1.0f);
        audioEngine.setLooping("battery", false);

        audioEngine.createSource("ambience", "ambience", true, AMBIENCE_GAIN);
        audioEngine.setLooping("ambience", true);
        audioEngine.play("ambience");

        gamePanel = new GamePanel();

        ship = new Ship(GamePanel.WIDTH / 2.0, GamePanel.HEIGHT / 2.0);
        gamePanel.setShip(ship);

        spawner = new AnimalSpawner(GamePanel.WIDTH, GamePanel.HEIGHT);

        inputHandler = new InputHandler();
        gamePanel.addKeyListener(inputHandler);

        gameLoop = new GameLoop();

        // Print summary when you close the app (Alt+F4 / window close)
        Runtime.getRuntime().addShutdownHook(new Thread(this::printSummaryStats));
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

        double t = (distancePx - ALIGN_NEAR_DIST) / (ALIGN_FAR_DIST - ALIGN_NEAR_DIST); // 0..1
        return ALIGN_DOT_NEAR + (ALIGN_DOT_FAR - ALIGN_DOT_NEAR) * t;
    }

    private void printSummaryStats() {
        System.out.println("========== AstroPaws Stats ==========");
        //System.out.println("Total spawns: " + totalSpawns);
        //System.out.println("Caught: " + totalCaught);
        //System.out.println("Missed (timed out): " + totalMissed);

        double catchRate = (totalSpawns > 0) ? (100.0 * totalCaught / totalSpawns) : 0.0;
        //System.out.printf("Catch rate: %.1f%%%n", catchRate);

        if (totalCaught > 0) {
            double avgSec = (totalFindTimeMs / 1000.0) / totalCaught;
            System.out.printf("Avg time to catch: %.2f seconds%n", avgSec);
        } else {
            System.out.println("Avg time to catch: N/A (no catches)");
        }
        System.out.println("Score: " + score);
        System.out.println("=====================================");
    }

    private void printLiveStatsLine(long nowMs, String eventLabel, long timeAliveMs) {
        double catchRate = (totalSpawns > 0) ? (100.0 * totalCaught / totalSpawns) : 0.0;
        double avgCatchSec = (totalCaught > 0) ? ((totalFindTimeMs / 1000.0) / totalCaught) : 0.0;

        System.out.println(
                "[" + nowMs + "] " + eventLabel +
                        " | spawns=" + totalSpawns +
                        " caught=" + totalCaught +
                        " missed=" + totalMissed +
                        String.format(" catchRate=%.1f%%", catchRate) +
                        (totalCaught > 0 ? String.format(" avgCatch=%.2fs", avgCatchSec) : " avgCatch=N/A") +
                        String.format(" lastAlive=%.2fs", timeAliveMs / 1000.0)
        );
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
                } catch (InterruptedException ignored) {}
            }
        }

        private void update() {
            long nowMs = System.currentTimeMillis();

            // Play delayed kaching if scheduled
            if (pendingKachingAtMs > 0 && nowMs >= pendingKachingAtMs) {
                audioEngine.playFromStart("kaching");
                pendingKachingAtMs = -1;
            }

            // Spawn/update target
            spawner.update();
            Cat cat = spawner.getCat();
            AudioBeacon beacon = spawner.getBeacon();
            gamePanel.setCat(cat);

            boolean hasTarget = (cat != null && beacon != null);

            // --- Detect spawn/despawn transitions for stats ---
            if (hasTarget && !prevHasTarget) {
                // Spawn event
                totalSpawns++;
                spawnStartMs = nowMs;
                System.out.println("Spawned cat #" + totalSpawns);
            } else if (!hasTarget && prevHasTarget) {
                // Despawn event
                long aliveMs = (spawnStartMs > 0) ? (nowMs - spawnStartMs) : 0;

                if (despawnedByCapture) {
                    // Capture path already counted when we triggered capture (we still log here)
                    despawnedByCapture = false; // reset
                    printLiveStatsLine(nowMs, "Cat removed (captured)", aliveMs);
                } else {
                    // Timed out / missed
                    totalMissed++;
                    audioEngine.playFromStart("battery");
                    printLiveStatsLine(nowMs, "Cat despawned (missed)", aliveMs);
                }

                spawnStartMs = -1;
                wasInRangeLastFrame = false;
            }
            prevHasTarget = hasTarget;

            // Ensure beacon is playing only when target exists
            if (!hasTarget) {
                if (audioEngine.isPlaying("beacon")) {
                    audioEngine.stop("beacon");
                }
                lastShipPos = null;
                lastVelTimeMs = 0;
                prevShootPressed = inputHandler.isShootPressed();

                // Keep ambience centered even with no target
                audioEngine.setSourcePosition(
                        "ambience",
                        (float) ship.getPosition().x, 0f, (float) ship.getPosition().y
                );
                audioEngine.setSourceVelocity("ambience", 0f, 0f, 0f);

                // Movement still works even if no target
                boolean leftPressed = inputHandler.isLeftPressed();
                boolean rightPressed = inputHandler.isRightPressed();
                if (leftPressed) ship.rotateLeft();
                if (rightPressed) ship.rotateRight();
                if (inputHandler.isThrustPressed()) ship.thrust();
                ship.update(GamePanel.WIDTH, GamePanel.HEIGHT);

                return;
            } else {
                if (!audioEngine.isPlaying("beacon")) {
                    audioEngine.play("beacon");
                }
            }

            // Pre-dot to decide sticky rotation BEFORE changing angle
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
            boolean alignedForSticky = dot0 > alignThreshold0;

            // Input: rotation (sticky if aligned), thrust
            boolean leftPressed = inputHandler.isLeftPressed();
            boolean rightPressed = inputHandler.isRightPressed();

            if (alignedForSticky) {
                if (leftPressed) ship.rotateLeft(STICKY_ROTATION_MULTIPLIER);
                if (rightPressed) ship.rotateRight(STICKY_ROTATION_MULTIPLIER);
            } else {
                if (leftPressed) ship.rotateLeft();
                if (rightPressed) ship.rotateRight();
            }

            if (inputHandler.isThrustPressed()) {
                ship.thrust();
            }

            // Movement update AFTER inputs
            ship.update(GamePanel.WIDTH, GamePanel.HEIGHT);

            // Track rotation amount (for alignment meow trigger)
            double currentAngle = ship.getAngle();
            double delta = Math.abs(currentAngle - lastAngle);
            if (delta > Math.PI) delta = (2.0 * Math.PI) - delta;
            rotationAccumulator += delta;
            lastAngle = currentAngle;

            // Listener velocity (Doppler)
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

            // Ambience centered on the player
            audioEngine.setSourcePosition(
                    "ambience",
                    (float) ship.getPosition().x, 0f, (float) ship.getPosition().y
            );
            audioEngine.setSourceVelocity("ambience", 0f, 0f, 0f);

            // Recompute forward/dot/distance AFTER rotation + movement
            Vector2D forward = ship.getForwardVector();

            double dx = beacon.getPosition().x - ship.getPosition().x;
            double dy = beacon.getPosition().y - ship.getPosition().y;
            double distance = Math.sqrt(dx * dx + dy * dy);

            double toCatX = dx;
            double toCatY = dy;
            if (distance > 0.0) {
                toCatX /= distance;
                toCatY /= distance;
            }

            double dot = forward.x * toCatX + forward.y * toCatY;

            double alignThreshold = dynamicAlignThreshold(distance);
            boolean alignedNow = dot > alignThreshold;

            boolean inRangeNow = distance <= CAPTURE_DISTANCE_PX;

            // One-time range entry beep + duck beacon briefly so beep cuts through
            if (inRangeNow && !wasInRangeLastFrame) {
                audioEngine.setSourcePosition(
                        "beep",
                        (float) ship.getPosition().x, 0f,
                        (float) ship.getPosition().y
                );
                audioEngine.playFromStart("beep");
                beaconDuckUntilMs = nowMs + BEACON_DUCK_DURATION_MS;
            }
            wasInRangeLastFrame = inRangeNow;

            // Listener + orientation
            audioEngine.setListenerPosition(
                    (float) ship.getPosition().x, 0f, (float) ship.getPosition().y
            );

            audioEngine.setListenerOrientation(
                    (float) forward.x, 0f, (float) forward.y,
                    0f, 1f, 0f
            );

            // Source position
            audioEngine.setSourcePosition(
                    "cat",
                    (float) beacon.getPosition().x, 0f, (float) beacon.getPosition().y
            );

            audioEngine.setSourcePosition(
                    "beacon",
                    (float) beacon.getPosition().x, 0f, (float) beacon.getPosition().y
            );

            // Static sources for now
            audioEngine.setSourceVelocity("cat", 0f, 0f, 0f);
            audioEngine.setSourceVelocity("beacon", 0f, 0f, 0f);

            // Beacon guidance modulation by alignment
            double clampedDot = Math.max(-1.0, Math.min(1.0, dot));
            double t = (clampedDot + 1.0) / 2.0; // [-1..1] -> [0..1]

            float basePitch = (float) (0.6 + 1.0 * t);   // 0.6 .. 1.6
            float baseGain = (float) (0.04 + 0.10 * t);  // 0.04 .. 0.14

            float pitch = basePitch;
            float gain = baseGain;

            // In-range cue: boost pitch/gain and pulse gain smoothly
            if (inRangeNow) {
                pitch = pitch * RANGE_BOOST_PITCH;

                double phase = (nowMs % RANGE_PULSE_PERIOD_MS) / (double) RANGE_PULSE_PERIOD_MS; // 0..1
                double pulse01 = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * phase); // 0..1
                float pulseFactor = (float) ((1.0 - RANGE_PULSE_DEPTH) + RANGE_PULSE_DEPTH * pulse01);

                gain = gain * RANGE_BOOST_GAIN * pulseFactor;
            }

            // Duck beacon briefly after beep so beep is noticeable
            if (nowMs < beaconDuckUntilMs) {
                gain *= 0.4f;
            }

            audioEngine.setSourcePitch("beacon", pitch);
            audioEngine.setSourceGain("beacon", gain);

            // Debug visuals
            gamePanel.setDebugData(
                    beacon.getPosition().x,
                    beacon.getPosition().y,
                    dot
            );

            // Alignment meow trigger (rotate + aligned using dynamic threshold)
            if (rotationAccumulator > Math.toRadians(10.0) && alignedNow) {
                audioEngine.playFromStart("cat");
                rotationAccumulator = 0.0;
            }

            // Capture on SPACE (edge-triggered + cooldown)
            boolean shootPressed = inputHandler.isShootPressed();
            boolean shootJustPressed = shootPressed && !prevShootPressed;
            prevShootPressed = shootPressed;

            if (shootJustPressed && (nowMs - lastCaptureAttemptMs) >= CAPTURE_COOLDOWN_MS) {
                lastCaptureAttemptMs = nowMs;

                boolean closeEnough = distance <= CAPTURE_DISTANCE_PX;

                // Always play whoosh so SPACE always has feedback
                audioEngine.playFromStart("whoosh");

                if (alignedNow && closeEnough) {
                    pendingKachingAtMs = nowMs + KACHING_DELAY_MS;

                    score++;
                    totalCaught++;

                    long findTimeMs = (spawnStartMs > 0) ? (nowMs - spawnStartMs) : 0;
                    totalFindTimeMs += findTimeMs;

                    System.out.println("Captured! Score = " + score);
                    astropaws.view.audio.TTS.speak("Score " + score);

                    // Mark that the upcoming despawn is a capture, not a miss
                    despawnedByCapture = true;

                    // Remove target; spawner will create a new one on next update
                    spawner.despawnNow();

                    // Print live stats line immediately on capture
                    printLiveStatsLine(nowMs, "Captured", findTimeMs);

                } else {
                    System.out.println(
                            "Missed capture. aligned=" + alignedNow +
                                    " close=" + closeEnough +
                                    " dot=" + dot +
                                    " dist=" + distance +
                                    " threshold=" + alignThreshold
                    );
                }
            }
        }
    }
}