package archfixture.dirty.domain;

import org.springframework.util.Assert;

/** Breaks domain purity: a domain class that calls Spring. */
public class DirtyDomain {
  public void run() {
    Assert.notNull("x", "x");
  }
}
