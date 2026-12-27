package cn.home.tvguard;

/** Only the current feature is unlocked. A foreground transition revokes the grant. */
final class Session {
    private Screen active = Screen.UNKNOWN;
    private boolean authorized;

    void reset(){active=Screen.UNKNOWN;authorized=false;}
    Screen page() { return active; }
    boolean needsPin() { return active.protectedPage() && !authorized; }
    boolean visit(Screen next) {
        if (next == Screen.UNKNOWN || next == active) return false;
        active = next;
        authorized = false;
        return true;
    }
    boolean allow(Screen verified) {
        if (!verified.protectedPage() || verified != active) return false;
        authorized = true;
        return true;
    }
}
