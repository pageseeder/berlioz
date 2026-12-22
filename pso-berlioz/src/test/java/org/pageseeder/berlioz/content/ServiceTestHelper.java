package org.pageseeder.berlioz.content;

import java.util.List;

import org.pageseeder.berlioz.xml.XmlWriter;

/**
 * Package-private access bridge: exposes {@link Service.Builder} to tests outside
 * the {@code content} package.
 */
public final class ServiceTestHelper {

  private ServiceTestHelper() {}

  /** Distinct instances compare equal, but each has its own service configuration. */
  public static final class EqualGenerator implements XmlGenerator {
    @Override public Response generate(Request request, XmlWriter xml) { return Response.ok(); }
    @Override public boolean equals(Object other) { return other instanceof EqualGenerator; }
    @Override public int hashCode() { return EqualGenerator.class.hashCode(); }
  }

  public static Service build(String id, ServiceStatusRule rule, BerliozGenerator... generators) {
    Service.Builder b = new Service.Builder().id(id).group("g").rule(rule);
    for (BerliozGenerator gen : generators) b.add(gen);
    return b.build();
  }

  public static Service buildDirect(String id, ServiceStatusRule rule, BerliozGenerator... generators) {
    Service.Builder b = new Service.Builder().id(id).group("g").rule(rule).direct(true);
    for (BerliozGenerator gen : generators) b.add(gen);
    return b.build();
  }

  public static Service buildWithParameters(String id, BerliozGenerator generator, Parameter... parameters) {
    return buildWithParametersOn(id, List.of(generator), 0, parameters);
  }

  public static Service buildWithParametersOn(String id, List<BerliozGenerator> generators,
                                              int configuredIndex, Parameter... parameters) {
    Service.Builder builder = new Service.Builder().id(id).group("g").rule(highestRule());
    for (int i = 0; i < generators.size(); i++) {
      builder.add(generators.get(i));
      if (i == configuredIndex) {
        for (Parameter parameter : parameters) builder.parameter(parameter);
      }
    }
    return builder.build();
  }

  public static ServiceStatusRule highestRule() {
    return ServiceStatusRule.DEFAULT_RULE;
  }

  public static ServiceStatusRule lowestRule() {
    return ServiceStatusRule.newInstance("*", "LOWEST");
  }

  public static ServiceStatusRule namedRule(String generatorName) {
    return ServiceStatusRule.newInstance("name:" + generatorName, "HIGHEST");
  }
}
