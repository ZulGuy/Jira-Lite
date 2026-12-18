package com.studying.backendservice.services;

import java.util.Set;

public interface SchemaService {
  Set<String> getSchemas();

  void invalidate();
}
