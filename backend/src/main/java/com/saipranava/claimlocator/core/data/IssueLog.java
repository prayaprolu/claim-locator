package com.saipranava.claimlocator.core.data;

import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.Severity;
import java.util.ArrayList;
import java.util.List;

/** Collects data issues for one file. */
final class IssueLog {
  private final String source;
  private final List<DataIssue> issues = new ArrayList<>();

  IssueLog(String source) {
    this.source = source;
  }

  void info(String ref, String code, String action) {
    issues.add(new DataIssue(Severity.INFO, source, ref, code, action));
  }

  void warn(String ref, String code, String action) {
    issues.add(new DataIssue(Severity.WARNING, source, ref, code, action));
  }

  void error(String ref, String code, String action) {
    issues.add(new DataIssue(Severity.ERROR, source, ref, code, action));
  }

  List<DataIssue> issues() {
    return issues;
  }
}
