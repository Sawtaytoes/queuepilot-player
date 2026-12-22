package dev.queuepilot.inspector;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.graphics.Rect;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.util.Xml;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.StringWriter;
import java.util.List;
import org.xmlpull.v1.XmlSerializer;

/** Emulator-only snapshot without waiting for playback animation to become globally idle. */
public class Dump extends Instrumentation {
  /** Reads nothing; play_again_smoke.py allows it, so the inspector may see media sessions. */
  public static class Listener extends NotificationListenerService {}

  private boolean isPlay;

  /** With {@code -e session play}, presses Play on every media session, as a phone does. */
  public void onCreate(Bundle arguments) {
    super.onCreate(arguments);
    isPlay = "play".equals(arguments.getString("session"));
    start();
  }

  public void onStart() {
    Bundle out = new Bundle();
    try {
      if (isPlay) {
        out.putInt("sessions", playSessions());
        // The app looks up who pressed Play, so this process must outlive the press.
        Thread.sleep(1000);
        finish(0, out);
        return;
      }
      AccessibilityNodeInfo root = null;
      for (int attempt = 0; attempt < 20 && root == null; attempt++) {
        root = getUiAutomation().getRootInActiveWindow();
        if (root == null) Thread.sleep(100);
      }
      if (root == null) throw new IllegalStateException("No active window");
      StringWriter writer = new StringWriter();
      XmlSerializer xml = Xml.newSerializer();
      xml.setOutput(writer);
      xml.startTag(null, "hierarchy");
      if (root != null) node(xml, root);
      xml.endTag(null, "hierarchy");
      xml.flush();
      out.putString("xml", writer.toString());
      finish(0, out);
    } catch (Exception error) {
      out.putString("error", error.toString());
      finish(1, out);
    }
  }

  private int playSessions() {
    // Android shows the sessions to an app that the person lets read notifications.
    ComponentName listener = new ComponentName(getContext(), Listener.class);
    List<MediaController> sessions =
        getContext().getSystemService(MediaSessionManager.class).getActiveSessions(listener);
    for (MediaController session : sessions) session.getTransportControls().play();
    return sessions.size();
  }

  private void node(XmlSerializer xml, AccessibilityNodeInfo n) throws Exception {
    xml.startTag(null, "node");
    xml.attribute(null, "text", value(n.getText()));
    xml.attribute(null, "content-desc", value(n.getContentDescription()));
    xml.attribute(null, "class", value(n.getClassName()));
    xml.attribute(null, "package", value(n.getPackageName()));
    xml.attribute(null, "resource-id", value(n.getViewIdResourceName()));
    xml.attribute(null, "selected", String.valueOf(n.isSelected()));
    xml.attribute(null, "checked", String.valueOf(n.isChecked()));
    xml.attribute(null, "state-desc", value(n.getStateDescription()));
    xml.attribute(null, "focused", String.valueOf(n.isFocused()));
    xml.attribute(null, "clickable", String.valueOf(n.isClickable()));
    xml.attribute(null, "enabled", String.valueOf(n.isEnabled()));
    Rect r = new Rect();
    n.getBoundsInScreen(r);
    xml.attribute(
        null, "bounds", "[" + r.left + "," + r.top + "][" + r.right + "," + r.bottom + "]");
    for (int i = 0; i < n.getChildCount(); i++) {
      AccessibilityNodeInfo c = n.getChild(i);
      if (c != null) {
        node(xml, c);
        c.recycle();
      }
    }
    xml.endTag(null, "node");
  }

  private String value(Object s) {
    return s == null ? "" : s.toString();
  }
}
