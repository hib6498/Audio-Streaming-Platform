package archfixture.b;

import java.io.File;
import java.nio.file.Path;

/** Breaks the statelessness rule: it uses the local file system. */
public class TouchesFiles {
  File file;
  Path path;
}
