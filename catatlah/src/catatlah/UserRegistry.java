package catatlah;

/** All accounts in a plain array with a counter. */
public class UserRegistry {

    private User[] users = new User[8];
    private int userCount = 0;

    public int size() {
        return userCount;
    }

    public User get(int index) {
        if (index < 0 || index >= userCount) {
            throw new IndexOutOfBoundsException("No user at " + index);
        }
        return users[index];
    }

    public User find(String username) {
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUsername().equalsIgnoreCase(username)) {
                return users[i];
            }
        }
        return null;
    }

    public void add(User user) {
        if (find(user.getUsername()) != null) {
            throw new IllegalArgumentException("Username " + user.getUsername() + " is taken");
        }
        if (userCount == users.length) {
            User[] bigger = new User[users.length * 2];
            for (int i = 0; i < userCount; i++) {
                bigger[i] = users[i];
            }
            users = bigger;
        }
        users[userCount++] = user;
    }

    /** Removes an account. Only used to roll back a sign-up whose save failed. */
    public boolean remove(String username) {
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUsername().equalsIgnoreCase(username)) {
                for (int j = i; j < userCount - 1; j++) {
                    users[j] = users[j + 1];
                }
                userCount--;
                users[userCount] = null;
                return true;
            }
        }
        return false;
    }

}
