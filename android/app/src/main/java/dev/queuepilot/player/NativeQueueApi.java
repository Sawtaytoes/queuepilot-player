package dev.queuepilot.player;

import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * QueuePilot JSON requests. Credentials stay on the explicitly configured origin.
 *
 * <p>Every request that carries the TV's Plex proof also names this install
 * ({@code X-QueuePilot-Device}) and, after the household TV PIN was entered, the unlock token
 * ({@code X-QueuePilot-Unlock}). The server binds an unlock to the device and the account it was
 * issued to, and answers 423 for a locked queue without it.
 */
final class NativeQueueApi {
  static final class Failure extends Exception {
    final int status;
    final JSONObject body;

    /**
     * QueuePilot answered with a JSON body. A plain-text or empty answer, such as a proxy's or an
     * older server's "404 Not Found", keeps its status but is not QueuePilot's refusal.
     */
    final boolean hasJsonBody;

    Failure(int status, String message, JSONObject body) {
      super(message);
      this.status = status;
      this.hasJsonBody = body != null;
      this.body = body == null ? new JSONObject() : body;
    }

    /** 423: the queue is locked on the TV and this device has no valid unlock. */
    boolean isLocked() {
      return status == 423 && body.optBoolean("isLocked");
    }
  }

  /** This install's stable identifier, the Plex client id. Set once at startup. */
  static volatile String deviceId = "";

  /** The unlock token from {@code POST /api/native/unlock}, or empty. Held in memory only. */
  static volatile String unlockToken = "";

  static JSONObject request(
      String origin, String path, JSONObject body, String header, String secret) throws Exception {
    return request(origin, path, body, header, secret, "");
  }

  static JSONObject request(
      String origin, String path, JSONObject body, String header, String secret, String proof)
      throws Exception {
    if (!secret.isEmpty() && !ServerConnectionPolicy.allowed(origin, true, false))
      throw new IllegalArgumentException(
          "Playback authorization requires HTTPS or a private local IP address");
    HttpURLConnection c =
        (HttpURLConnection) URI.create(PlexCatalog.url(origin, path)).toURL().openConnection();
    c.setInstanceFollowRedirects(false);
    c.setConnectTimeout(8000);
    c.setReadTimeout(path.endsWith("/events") ? 15000 : 120000);
    c.setRequestProperty("Accept", "application/json");
    if (!secret.isEmpty()) c.setRequestProperty(header, secret);
    if (!proof.isEmpty()) c.setRequestProperty("X-Plex-Profile-Token", proof);
    // Every authorized request names this install and carries the unlock, whichever header
    // holds its credential: most routes send the Plex proof as "header", not as "proof".
    if (!secret.isEmpty() || !proof.isEmpty()) {
      if (!deviceId.isEmpty()) c.setRequestProperty("X-QueuePilot-Device", deviceId);
      if (!unlockToken.isEmpty()) c.setRequestProperty("X-QueuePilot-Unlock", unlockToken);
    }
    try {
      if (body != null) {
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        // No streaming mode, so the platform's HTTP client holds the body itself. A server closes
        // a kept-alive connection when it has been idle, and a request sent as it closes fails
        // with "unexpected end of stream". The client sends a request again on another connection
        // when a recycled connection dropped it, but only a body it holds can be sent again.
        // tools/kept_connection_smoke.py checks a queue start.
        try (var out = c.getOutputStream()) {
          out.write(bytes);
        }
      }
      int status = c.getResponseCode();
      try (var in = status < 400 ? c.getInputStream() : c.getErrorStream();
          var out = new java.io.ByteArrayOutputStream()) {
        if (in == null && status >= 400)
          throw new Failure(status, "QueuePilot is unavailable", null);
        if (in == null) throw new IllegalStateException("QueuePilot is unavailable");
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) {
          if (out.size() + n > 8 * 1024 * 1024)
            throw new IllegalStateException("Response too large");
          out.write(buffer, 0, n);
        }
        String text = out.toString(StandardCharsets.UTF_8.name());
        if (status >= 400) {
          // A refusal keeps its status even when its body is not JSON: an older server, or a
          // proxy, answers an unknown route with a plain "404 Not Found".
          JSONObject refusal = errorBody(text);
          throw new Failure(
              status,
              refusal == null
                  ? "QueuePilot is unavailable"
                  : refusal.optString("error", "QueuePilot is unavailable"),
              refusal);
        }
        return new JSONObject(text);
      }
    } finally {
      c.disconnect();
    }
  }

  /** A refusal's JSON body, or null when the body is plain text or empty. */
  static JSONObject errorBody(String text) {
    try {
      return new JSONObject(text);
    } catch (org.json.JSONException notJson) {
      return null;
    }
  }

  /**
   * The status the playback outbox acts on: a QueuePilot refusal's, or 0 (try again later) for a
   * network error or an answer without a JSON body, which a proxy may send briefly during a
   * deploy. Only a refusal from QueuePilot itself puts a session's events aside for review.
   */
  static int outboxStatus(JSONObject record, Exception error) {
    if (!(error instanceof Failure failure) || !isRefusal(failure)) return 0;
    boolean isProxys =
        record.optBoolean(HAS_REFUSAL)
            && PendingEvents.isRejection(failure.status)
            && !failure.body.optBoolean("isSessionRefusal");
    return isProxys ? 0 : failure.status;
  }

  /**
   * In a session's plan: its server marks a refused event with {@code isSessionRefusal}, so a JSON
   * 403 without the mark is a proxy's. A plan without this field is from an older server.
   */
  static final String HAS_REFUSAL = "hasSessionRefusalField";

  /**
   * QueuePilot refuses an event with JSON that names the reason in {@code error}, and never with a
   * 404 (an unknown session is a 403). Anything else, such as a proxy's JSON 404 while a route is
   * briefly unavailable, is no refusal.
   */
  private static boolean isRefusal(Failure failure) {
    return failure.hasJsonBody
        && failure.status != 404
        && !failure.body.optString("error").isEmpty();
  }
}
