package archfixture.b;

import org.springframework.beans.factory.annotation.Autowired;

/** Breaks both injection rules: @Autowired on a field. */
public class FieldInjected {
  @Autowired private Object dependency;
}
