package archfixture.b;

/** Takes its dependency through the constructor: no rule may flag it. */
public class ConstructorInjected {
  private final Object dependency;

  public ConstructorInjected(Object dependency) {
    this.dependency = dependency;
  }
}
