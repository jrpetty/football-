package com.jrpetty.mcassistant.client;

/**
 * [siege] The engines' motion as plain functions of time (ticks since the word to fire, how far wound), so the renderer
 * draws a weighty, keyframed swing and nothing jumps between frames: the trebuchet's arm winched down, then whipping over
 * with the counterweight's fall, following through and swinging back to settle; its sling trailing and opening at the
 * release; the mangonel's arm snapping into its crossbar and bouncing; the ballista's string drawn and its limbs' thrum;
 * the cannon's recoil and the crew's push back; the ram's swing.
 */
final class SiegeAnim {

    private SiegeAnim() {}

    // ------------------------------------------------------------------ the trebuchet

    /** The arm's angle (degrees, the long arm from straight up, forward positive) wound down this far. */
    static final float TREB_COCKED = -140.0F, TREB_RELEASE_AT = 15.0F;

    static float trebArmWound(float wind) {
        float w = Math.max(0, Math.min(1, wind));
        float e = w * w * (3 - 2 * w);                         // slow to start, slow to finish, as the winch's ratchet
        return TREB_COCKED * e;
    }

    /** Fired {@code t} ticks ago: the swing (accelerating as the weight falls), the follow-through, the settle. */
    static float trebArmFired(float t) {
        if (t < 0) return TREB_COCKED;
        if (t < TREB_RELEASE_AT) {
            float s = t / TREB_RELEASE_AT;
            return TREB_COCKED + (TREB_COCKED * -1 + 26.0F) * s * s;          // to +26° at the release
        }
        float b = 4.0F;
        if (t < TREB_RELEASE_AT + b) {
            float s = (t - TREB_RELEASE_AT) / b;
            return 26.0F + 42.0F * (1 - (1 - s) * (1 - s));                   // on over the top, slowing
        }
        float c = t - TREB_RELEASE_AT - b;
        return (float) (68.0 * Math.cos(Math.PI * c / 17.0) * Math.exp(-c / 12.0));   // back and forth to rest (still by the time its crew wind)
    }

    /** The sling's direction (degrees, as the arm's), its tip at the arm's end: trailing, opening, released, dangling. */
    static float trebSling(float arm, boolean firing, float t, float laid) {
        if (!firing) {
            // Hanging (180) till its crew lay it out forward along the trough ([loading] its own step).
            laid = Math.max(0, Math.min(1, laid));
            return 180.0F + (142.0F - 180.0F) * laid;
        }
        if (t < TREB_RELEASE_AT) {
            float s = t / TREB_RELEASE_AT;
            float lag = 90.0F * (1 - (float) Math.pow(s, 1.6));              // trailing the tip, then whipping round into line
            float a = arm - lag;
            float inTrough = 142.0F - 360.0F;                                 // at first it still lies forward in the trough
            float early = Math.max(0, 1 - s * 2.2F);
            return a * (1 - early) + inTrough * early;
        }
        // Let go: whips on past the arm, then falls to hang and swings.
        float c = t - TREB_RELEASE_AT;
        float start = arm + 35.0F;
        return (float) (180.0 + (start - 180.0) * Math.exp(-c / 14.0) * Math.cos(c * 0.28));
    }

    /** The counterweight's swing off plumb (degrees): it lags the arm's turn. */
    static float trebWeightSway(float armNow, float armBefore, float idle) {
        float s = -(armNow - armBefore) * 1.1F;
        return Math.max(-38, Math.min(38, s)) + idle;
    }

    /** The frame's rock when the weight drops (degrees of pitch), and its hop. */
    static float trebFrameRock(float t) {
        if (t < 12 || t > 44) return 0;
        float c = t - 12;
        return (float) (-2.2 * Math.sin(c * 0.55) * Math.exp(-c / 8.0));
    }

    // ------------------------------------------------------------------ the mangonel

    static final float MANG_REST = 38.0F, MANG_COCKED = -78.0F, MANG_RELEASE_AT = 4.0F;

    static float mangArm(float wind, boolean firing, float t) {
        if (!firing) {
            float w = Math.max(0, Math.min(1, wind));
            return MANG_REST + (MANG_COCKED - MANG_REST) * w * w * (3 - 2 * w);
        }
        if (t < MANG_RELEASE_AT) {
            float s = t / MANG_RELEASE_AT;
            return MANG_COCKED + (MANG_REST - MANG_COCKED) * s * s * s;      // the torsion unwinding: faster and faster
        }
        float c = t - MANG_RELEASE_AT;
        return (float) (MANG_REST - 14.0 * Math.exp(-c / 4.0) * Math.abs(Math.sin(Math.PI * c / 5.0)));   // the crack on the bar, the bounce
    }

    /** The whole mangonel's jolt as the arm strikes the bar (a hop of its back end, in blocks). */
    static float mangHop(boolean firing, float t) {
        if (!firing || t < MANG_RELEASE_AT) return 0;
        float c = t - MANG_RELEASE_AT;
        return (float) (0.12 * Math.exp(-c / 3.0) * Math.abs(Math.sin(c * 0.9)));
    }

    // ------------------------------------------------------------------ the ballista

    /** How far its string is drawn back (0 to 1), and its limbs' bend. */
    static float ballDraw(float wind, boolean firing, float t) {
        if (!firing) return Math.max(0, Math.min(1, wind));
        if (t < 2.0F) return 1 - t / 2.0F;
        return 0;
    }

    /** The limbs' thrum after the string goes (degrees). */
    static float ballThrum(boolean firing, float t) {
        if (!firing || t < 2) return 0;
        float c = t - 2;
        return (float) (9.0 * Math.exp(-c / 5.0) * Math.sin(c * 2.3));
    }

    // ------------------------------------------------------------------ the cannon

    /** The carriage's run back from the blast and the crew's push forward again (blocks back). */
    static float cannonRecoil(float sinceBlast) {
        if (sinceBlast < 0 || sinceBlast > 120) return 0;
        if (sinceBlast < 12) return (float) (1.2 * (1 - Math.exp(-sinceBlast / 2.5)));
        float back = (float) (1.2 * (1 - Math.exp(-12 / 2.5)));
        if (sinceBlast < 30) return back;
        if (sinceBlast < 90) {
            float s = (sinceBlast - 30) / 60.0F;
            return back * (1 - s * s * (3 - 2 * s));
        }
        return 0;
    }

    /** The barrel's kick up at the blast (degrees). */
    static float cannonKick(float sinceBlast) {
        if (sinceBlast < 0 || sinceBlast > 20) return 0;
        return (float) (6.0 * Math.exp(-sinceBlast / 3.0) * Math.cos(sinceBlast * 0.6));
    }

    /** The rammer in the bore while it is charged (0 out, 1 home): in and out, three strokes. */
    static float rammer(float wind) {
        if (wind <= 0.05F || wind >= 0.97F) return 0;
        return (float) Math.abs(Math.sin(wind * Math.PI * 3));
    }

    // ------------------------------------------------------------------ the ram

    /** The log's swing on its chains (degrees, forward positive), {@code t} ticks since the last blow, at a gate. */
    static float ramSwing(float t, int every, boolean battering, float idle, boolean heave) {
        if (!battering) return idle;
        float c = Math.min(t, every);
        if (c < 5) return (float) (-9.0 * Math.sin(Math.PI * c / 10.0));           // the jolt back off the gate
        float back = every - 16;
        float far = heave ? 34.0F : 19.0F;                                           // a heave: drawn back further, all together
        if (c < back) {
            float s = (c - 5) / Math.max(1, back - 5);
            return -9.0F - far * s * s * (3 - 2 * s);                                // drawn back by the crew
        }
        float s = (c - back) / 16.0F;
        return -9.0F - far + (21.0F + far) * s * s;                                  // run in, faster, to the gate
    }
}
