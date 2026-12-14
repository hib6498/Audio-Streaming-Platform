package archfixture.b;

import archfixture.a.OwnedEntity;

/** Breaks the rule: module "b" holds module "a"'s entity. */
public class UsesOthersData {
  OwnedEntity entity;
}
