package catatlah;

/** One Profile per student, in a plain array with a counter. */
public class ProfileBook {

    private Profile[] profiles = new Profile[8];
    private int profileCount = 0;

    public int size() {
        return profileCount;
    }

    public Profile get(int index) {
        if (index < 0 || index >= profileCount) {
            throw new IndexOutOfBoundsException("No profile at " + index);
        }
        return profiles[index];
    }

    public Profile find(String username) {
        for (int i = 0; i < profileCount; i++) {
            if (profiles[i].getUsername().equals(username)) {
                return profiles[i];
            }
        }
        return null;
    }

    /** The user's profile, created empty on first use. */
    public Profile forUser(String username) {
        Profile p = find(username);
        if (p == null) {
            p = new Profile(username);
            add(p);
        }
        return p;
    }

    public void add(Profile profile) {
        if (find(profile.getUsername()) != null) {
            throw new IllegalArgumentException("Profile for " + profile.getUsername() + " already exists");
        }
        if (profileCount == profiles.length) {
            Profile[] bigger = new Profile[profiles.length * 2];
            for (int i = 0; i < profileCount; i++) {
                bigger[i] = profiles[i];
            }
            profiles = bigger;
        }
        profiles[profileCount++] = profile;
    }

    /** Removes a profile. Only used to roll back a sign-up whose save failed. */
    public boolean remove(String username) {
        for (int i = 0; i < profileCount; i++) {
            if (profiles[i].getUsername().equals(username)) {
                for (int j = i; j < profileCount - 1; j++) {
                    profiles[j] = profiles[j + 1];
                }
                profileCount--;
                profiles[profileCount] = null;
                return true;
            }
        }
        return false;
    }
}
