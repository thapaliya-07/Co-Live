package com.example.co_live.testing;

import android.os.Bundle;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.MemoryCacheSettings;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Source;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Points the app's Firebase at the Auth and Firestore emulators on this computer, so the
 * integration tests never touch the real project. Start them first, from the repo root:
 *
 *   cd firestore-tests && npm install && npm run emulators
 *
 * The Android emulator reaches this computer at 10.0.2.2. For a real phone, run
 * {@code adb reverse tcp:8080 tcp:8080 && adb reverse tcp:9099 tcp:9099} and pass
 * {@code -Pandroid.testInstrumentationRunnerArguments.emulatorHost=127.0.0.1}.
 */
public final class Emulators {
    public static final int AUTH_PORT = 9099;
    public static final int FIRESTORE_PORT = 8080;
    public static final String PASSWORD = "Roommate-pass-42";
    private static final long TIMEOUT_SECONDS = 30;

    private static boolean connected;

    private Emulators() {}

    /** A test account: signed up through Firebase Auth, with the profile the app saves at sign-up. */
    public static final class Account {
        public final String uid;
        public final String email;
        public final String name;

        Account(String uid, String email, String name) {
            this.uid = uid;
            this.email = email;
            this.name = name;
        }
    }

    /** Call first in every test class, before any repository or screen touches Firebase. */
    public static synchronized void connect() throws IOException {
        if (connected) return;
        String host = host();
        requireRunning(host, FIRESTORE_PORT);
        requireRunning(host, AUTH_PORT);
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        // Nothing kept on the device between runs: every read in a test reflects the emulator.
        db.setFirestoreSettings(new FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build());
        db.useEmulator(host, FIRESTORE_PORT);
        FirebaseAuth.getInstance().useEmulator(host, AUTH_PORT);
        FirebaseAuth.getInstance().signOut();
        // Start from an empty emulator so earlier runs cannot change the results.
        delete(host, FIRESTORE_PORT, "/emulator/v1/projects/" + projectId() + "/databases/(default)/documents");
        delete(host, AUTH_PORT, "/emulator/v1/projects/" + projectId() + "/accounts");
        connected = true;
    }

    /** Creates an account and leaves it signed in, like finishing the Register screen. */
    public static Account signUp(String fullName) throws Exception {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        auth.signOut();
        String first = fullName.split(" ")[0].toLowerCase(Locale.US);
        String email = first + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        await(auth.createUserWithEmailAndPassword(email, PASSWORD));
        FirebaseUser user = auth.getCurrentUser();
        await(user.updateProfile(new UserProfileChangeRequest.Builder().setDisplayName(fullName).build()));
        Map<String, Object> profile = new HashMap<>();
        profile.put("uid", user.getUid());
        profile.put("displayName", fullName);
        profile.put("phone", "555 0100");
        profile.put("updatedAt", FieldValue.serverTimestamp());
        await(FirebaseFirestore.getInstance().collection("users").document(user.getUid())
                .set(profile, SetOptions.merge()));
        return new Account(user.getUid(), email, fullName);
    }

    /** Switches the app to another roommate, like logging out and back in on a shared phone. */
    public static void signInAs(Account account) throws Exception {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() != null && account.uid.equals(auth.getCurrentUser().getUid())) return;
        auth.signOut();
        await(auth.signInWithEmailAndPassword(account.email, PASSWORD));
    }

    public static void signOut() {
        FirebaseAuth.getInstance().signOut();
    }

    /** Reads a document from the emulator as the signed-in user, never from a local cache. */
    public static DocumentSnapshot read(String path) throws Exception {
        return await(FirebaseFirestore.getInstance().document(path).get(Source.SERVER));
    }

    public static <T> T await(Task<T> task) throws Exception {
        try {
            return Tasks.await(task, TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw e;
        }
    }

    /** Runs a write that must be refused and returns why, so a test can check the reason. */
    public static FirebaseFirestoreException.Code refused(Task<?> task) throws Exception {
        try {
            await(task);
        } catch (FirebaseFirestoreException e) {
            return e.getCode();
        }
        throw new AssertionError("Expected this to be refused, but it went through.");
    }

    private static String host() {
        Bundle args = InstrumentationRegistry.getArguments();
        String host = args.getString("emulatorHost");
        return host == null || host.isEmpty() ? "10.0.2.2" : host;
    }

    private static String projectId() {
        return FirebaseApp.getInstance().getOptions().getProjectId();
    }

    private static void requireRunning(String host, int port) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL("http://" + host + ":" + port + "/").openConnection();
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3000);
            connection.getResponseCode();
        } catch (IOException e) {
            throw new IOException("The Firebase emulators are not running at " + host + ":" + port
                    + ". In a Terminal, from the project folder: cd firestore-tests && npm run emulators", e);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static void delete(String host, int port, String path) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL("http://" + host + ":" + port + path).openConnection();
        try {
            connection.setRequestMethod("DELETE");
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("Could not clear the emulator (" + path + "): HTTP " + status);
        } finally {
            connection.disconnect();
        }
    }
}
