package thecook

import org.junit.Test

class DeliberateFailureTest {
  @Test void failsToProveThatPullRequestsRunTheTests() {
    assert 1 + 1 == 3
  }
}
