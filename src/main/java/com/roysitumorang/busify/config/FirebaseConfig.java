package com.roysitumorang.busify.config;

/**
 * Push notifications through Firebase Cloud Messaging. Without a project they are off.
 *
 * @param credentials the service account's JSON file in base64
 */
public record FirebaseConfig(String baseUrl, String projectId, String credentials) {
    static FirebaseConfig from(Environment environment) {
        String projectId = environment.optional("FIREBASE_PROJECT_ID", "");
        return new FirebaseConfig(
                environment.optional("FIREBASE_BASE_URL", "https://fcm.googleapis.com"),
                projectId,
                projectId.isEmpty() ? "" : environment.required("GOOGLE_APPLICATION_CREDENTIALS"));
    }

    public boolean isOn() {
        return !projectId.isEmpty();
    }
}
