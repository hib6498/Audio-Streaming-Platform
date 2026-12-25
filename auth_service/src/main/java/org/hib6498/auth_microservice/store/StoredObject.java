package org.hib6498.auth_microservice.store;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;

/** An opened object. Closing it releases the connection to the store. */
public record StoredObject(InputStream content, long sizeBytes, String contentType)
    implements Closeable {
  @Override
  public void close() throws IOException {
    content.close();
  }
}
