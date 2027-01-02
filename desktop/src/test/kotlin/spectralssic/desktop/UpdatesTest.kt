package spectralssic.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdatesTest {
  private val releases =
    """[{"tag_name":"v9.0.0","id":1},{"tag_name":"pc-v1.9.0"},{"tag_name":"pc-v1.10.0"},
       {"tag_name":"pc-v2.0.0","draft":true}]"""

  @Test
  fun onlyNewerWindowsReleasesCount() {
    assertEquals("1.10.0", Updates.newest(releases, "1.2.0")?.version)
    assertNull(Updates.newest(releases, "1.10.0"))
    assertNull(Updates.newest(releases, "1.11"))
  }
}
