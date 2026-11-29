package dev.queuepilot.player;

import static org.junit.Assert.*;

import org.junit.Test;

/** Every request to a Plex server carries the mark that QueuePilot's server skips in the log. */
public class PlexClientMarkTest {
  @Test
  public void anAddressWithNoQueryGetsTheMarkAsItsQuery() {
    assertEquals(
        "https://media.example.com:32400/library/metadata/7?queuepilot-client=tv",
        PlexCatalog.marked("https://media.example.com:32400/library/metadata/7"));
  }

  @Test
  public void anAddressWithAQueryKeepsItAndAddsTheMark() {
    assertEquals(
        "https://media.example.com/:/timeline?state=playing&time=4&queuepilot-client=tv",
        PlexCatalog.marked("https://media.example.com/:/timeline?state=playing&time=4"));
  }

  @Test
  public void theMarkGoesBeforeAFragment() {
    assertEquals(
        "https://media.example.com/photo?width=240&queuepilot-client=tv#top",
        PlexCatalog.marked("https://media.example.com/photo?width=240#top"));
  }
}
