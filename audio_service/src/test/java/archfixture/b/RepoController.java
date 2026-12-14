package archfixture.b;

import archfixture.a.OwnedRepository;

/** Breaks the controller rule: a controller that holds a repository. */
public class RepoController {
  OwnedRepository repository;
}
