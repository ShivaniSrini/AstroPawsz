package astropaws.controller;

import astropaws.model.AudioBeacon;
import astropaws.model.Ship;
import astropaws.model.Vector2D;
import astropaws.view.audio.TTS;

public class TutorialManager {

    public enum Step {
        NOT_STARTED,
        MOVE,
        TURN,
        EXPLAIN_BEACON,
        EXPLAIN_DIRECTION,
        PING,
        FIND_TARGET,
        EXPLAIN_RANGE,
        CAPTURE,
        COMPLETE
    }

    private Step currentStep = Step.NOT_STARTED;

    private boolean active = false;
    private boolean thrustUsed = false;
    private boolean pingUsed = false;
    private boolean directionUsed = false;
    private double rotationAccum = 0.0;

    // Prevent repeating the same explanation every frame
    private boolean stepMessageSpoken = false;

    public void announceModeSelection() {
        TTS.speak("Press T for tutorial mode, or P to start the main game.");
    }

    public void start() {
        active = true;
        currentStep = Step.MOVE;
        thrustUsed = false;
        pingUsed = false;
        directionUsed = false;
        rotationAccum = 0.0;
        stepMessageSpoken = false;

        speakCurrentStepMessage();
    }

    public boolean isActive() {
        return active;
    }

    public boolean isComplete() {
        return currentStep == Step.COMPLETE;
    }

    public boolean hasStarted() {
        return currentStep != Step.NOT_STARTED;
    }

    public Step getCurrentStep() {
        return currentStep;
    }

    public void recordThrustUsed() {
        if (!active) return;
        thrustUsed = true;
    }

    public void recordPingUsed() {
        if (!active) return;
        pingUsed = true;
    }
    public void recordDirectionUsed() {
        if (!active) return;
        directionUsed = true;
    }

    public void recordRotationDelta(double deltaRadians) {
        if (!active) return;
        if (currentStep == Step.TURN) {
            rotationAccum += deltaRadians;
        }
    }

    public void onCaptureSuccess() {
        if (!active) return;

        if (currentStep == Step.CAPTURE) {
            currentStep = Step.COMPLETE;
            active = false;
        }
    }

    public void update(Ship ship, AudioBeacon beacon, double alignThreshold, boolean inRangeNow) {
        if (!active) return;

        switch (currentStep) {
            case MOVE:
                if (thrustUsed) {
                    advanceTo(Step.TURN);
                }
                break;

            case TURN:
                if (rotationAccum >= Math.toRadians(90.0)) {
                    advanceTo(Step.EXPLAIN_BEACON);
                }
                break;

            case EXPLAIN_BEACON:
                if (stepMessageSpoken) {
                    advanceTo(Step.EXPLAIN_DIRECTION);
                }
                break;
            case EXPLAIN_DIRECTION:
                if (directionUsed) {
                    advanceTo(Step.PING);
                }
            case PING:
                if (pingUsed) {
                    advanceTo(Step.FIND_TARGET);
                }
                break;

            case FIND_TARGET:
                if (beacon == null) return;

                Vector2D forward = ship.getForwardVector();

                double dx = beacon.getPosition().x - ship.getPosition().x;
                double dy = beacon.getPosition().y - ship.getPosition().y;
                double distance = Math.sqrt(dx * dx + dy * dy);

                if (distance <= 0.0) return;

                double toTargetX = dx / distance;
                double toTargetY = dy / distance;

                double dot = forward.x * toTargetX + forward.y * toTargetY;

                if (dot > alignThreshold) {
                    advanceTo(Step.EXPLAIN_RANGE);
                }
                break;

            case EXPLAIN_RANGE:
                if (inRangeNow) {
                    advanceTo(Step.CAPTURE);
                }
                break;

            case CAPTURE:
                // waits for successful capture
                break;

            case COMPLETE:
            case NOT_STARTED:
                break;
        }
    }

    private void advanceTo(Step nextStep) {
        currentStep = nextStep;
        stepMessageSpoken = false;
        speakCurrentStepMessage();
    }

    private void speakCurrentStepMessage() {
        switch (currentStep) {
            case MOVE:
                TTS.speak("Tutorial mode. Press Up Arrow to move your ship forward.");
                break;

            case TURN:
                TTS.speak("Good. Now use Left and Right Arrow to turn. Notice how the sound changes as you rotate.");
                break;

            case EXPLAIN_BEACON:
                TTS.speak("The beacon sound shows direction. When it becomes clearer and a little higher, you are facing the target.");
                break;
            case EXPLAIN_DIRECTION:
                TTS.speak("Press num pad 0. to find out direction you're facing anytime");
                break;

            case PING:
                TTS.speak("Press Down Arrow to hear the cat's meow from anywhere on the map. Use this when you feel lost or want to check the target's location.");
                break;

            case FIND_TARGET:
                TTS.speak("Good. Now turn until the sound is centered, then move forward.");
                break;

            case EXPLAIN_RANGE:
                TTS.speak("As you get closer, the sound gets louder. A pulse means you are in capture range.");
                break;

            case CAPTURE:
                TTS.speak("Now press Space to capture when you are aligned and close enough.");
                break;

            case COMPLETE:
            case NOT_STARTED:
                break;
        }

        stepMessageSpoken = true;
    }
}