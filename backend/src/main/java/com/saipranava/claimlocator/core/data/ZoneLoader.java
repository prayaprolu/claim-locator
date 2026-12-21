package com.saipranava.claimlocator.core.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.model.Zone;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.geom.util.GeometryFixer;
import org.locationtech.jts.operation.valid.IsValidOp;

/**
 * Parses and validates {@code service_zones.geojson}.
 *
 * <p>Policy: a zone feature we cannot interpret with certainty is dropped (and reported) rather
 * than guessed, except for two corrections that are unambiguous and safe: closing an unclosed ring,
 * and swapping lat/lon when <em>every</em> coordinate of the feature is swapped.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class ZoneLoader {

  static final String SOURCE = "service_zones.geojson";
  private static final Pattern ZONE_ID = Pattern.compile("[A-Z0-9_-]{1,20}");
  private static final int MAX_NAME = 80;

  private final GeometryFactory factory = new GeometryFactory(new PrecisionModel(), 4326);
  private final ObjectMapper mapper = new ObjectMapper();

  /** Result of loading: every usable zone version plus the issues found. */
  public record Result(List<Zone> zones, List<DataIssue> issues) {}

  public Result load(InputStream in) {
    JsonNode root;
    try {
      root = mapper.readTree(in);
    } catch (IOException e) {
      throw new DataLoadException(SOURCE + " is not valid JSON", e);
    }
    if (root == null
        || !"FeatureCollection".equals(root.path("type").asText())
        || !root.path("features").isArray()) {
      throw new DataLoadException(SOURCE + " is not a GeoJSON FeatureCollection");
    }

    IssueLog log = new IssueLog(SOURCE);
    List<Zone> zones = new ArrayList<>();
    int index = 0;
    for (JsonNode feature : root.path("features")) {
      Zone zone = parseFeature(feature, index++, log);
      if (zone != null) {
        zones.add(zone);
      }
    }
    return new Result(zones, log.issues());
  }

  private Zone parseFeature(JsonNode feature, int index, IssueLog log) {
    JsonNode props = feature.path("properties");
    String rawId = props.path("zone_id").asText("").strip();
    String ref = rawId.isEmpty() ? "feature#" + index : rawId + " (feature#" + index + ")";

    if (!ZONE_ID.matcher(rawId).matches()) {
      log.error(ref, "INVALID_ZONE_ID", "Zone skipped: zone_id missing or not [A-Z0-9_-].");
      return null;
    }

    String name = DisplayText.clean(props.path("name").asText(null), MAX_NAME);
    if (name.isEmpty()) {
      name = rawId;
      log.warn(ref, "MISSING_NAME", "Zone id used as display name.");
    } else if (!name.equals(DisplayText.squash(props.path("name").asText()))) {
      log.warn(ref, "NAME_SANITISED", "Markup/control characters removed from name.");
    }

    JsonNode priorityNode = props.path("priority");
    if (!priorityNode.isIntegralNumber() || priorityNode.asInt() < 0) {
      log.error(ref, "INVALID_PRIORITY", "Zone skipped: priority must be a non-negative integer.");
      return null;
    }

    JsonNode activeNode = props.path("active");
    if (!activeNode.isBoolean()) {
      log.error(ref, "INVALID_ACTIVE", "Zone skipped: active must be true or false.");
      return null;
    }

    LocalDate validFrom;
    LocalDate validTo;
    try {
      validFrom = LocalDate.parse(props.path("valid_from").asText(""));
      JsonNode to = props.path("valid_to");
      validTo = to.isNull() || to.isMissingNode() ? null : LocalDate.parse(to.asText());
    } catch (DateTimeParseException e) {
      log.error(ref, "INVALID_VALIDITY_DATE", "Zone skipped: valid_from/valid_to not ISO dates.");
      return null;
    }
    if (validTo != null && validTo.isBefore(validFrom)) {
      log.error(ref, "VALIDITY_REVERSED", "Zone skipped: valid_to is before valid_from.");
      return null;
    }

    Geometry geometry = parseGeometry(feature.path("geometry"), ref, log);
    if (geometry == null) {
      return null;
    }

    if (!activeNode.asBoolean()) {
      log.info(ref, "ZONE_INACTIVE", "Zone is marked inactive and is never matched.");
    }
    if (props.hasNonNull("notes")) {
      log.info(ref, "HAS_NOTES", "Free-text notes are kept out of API responses.");
    }

    return new Zone(
        rawId,
        name,
        priorityNode.asInt(),
        activeNode.asBoolean(),
        validFrom,
        validTo,
        geometry,
        outerShell(geometry));
  }

  private Geometry parseGeometry(JsonNode geom, String ref, IssueLog log) {
    String type = geom.path("type").asText("");
    JsonNode coords = geom.path("coordinates");
    List<List<List<Coordinate>>> polygons = new ArrayList<>();
    try {
      switch (type) {
        case "Polygon" -> polygons.add(readPolygon(coords));
        case "MultiPolygon" -> {
          for (JsonNode p : coords) {
            polygons.add(readPolygon(p));
          }
        }
        default -> {
          log.error(ref, "UNSUPPORTED_GEOMETRY", "Zone skipped: geometry type '" + type + "'.");
          return null;
        }
      }
    } catch (IllegalArgumentException e) {
      log.error(ref, "MALFORMED_COORDINATES", "Zone skipped: " + e.getMessage());
      return null;
    }
    if (polygons.isEmpty()) {
      log.error(ref, "EMPTY_GEOMETRY", "Zone skipped: no polygons.");
      return null;
    }

    if (!fixAxisOrder(polygons, ref, log)) {
      return null;
    }

    List<Polygon> built = new ArrayList<>();
    for (List<List<Coordinate>> rings : polygons) {
      LinearRing shell = toRing(rings.get(0), ref, log);
      LinearRing[] holes = new LinearRing[rings.size() - 1];
      for (int i = 1; i < rings.size(); i++) {
        holes[i - 1] = toRing(rings.get(i), ref, log);
      }
      if (shell == null || Arrays.stream(holes).anyMatch(h -> h == null)) {
        log.error(ref, "DEGENERATE_RING", "Zone skipped: a ring has fewer than 3 points.");
        return null;
      }
      built.add(factory.createPolygon(shell, holes));
    }
    Geometry geometry =
        built.size() == 1
            ? built.get(0)
            : factory.createMultiPolygon(built.toArray(Polygon[]::new));

    IsValidOp validity = new IsValidOp(geometry);
    if (!validity.isValid()) {
      String reason = validity.getValidationError().getMessage();
      Geometry fixed = GeometryFixer.fix(geometry);
      if (fixed.isEmpty() || fixed.getArea() == 0) {
        log.error(ref, "INVALID_GEOMETRY", "Zone skipped: " + reason + " (could not repair).");
        return null;
      }
      log.warn(
          ref,
          "INVALID_GEOMETRY_REPAIRED",
          "Geometry was invalid ("
              + reason
              + "); repaired with JTS GeometryFixer. Claims team should redraw this zone.");
      geometry = fixed;
    }
    return geometry;
  }

  private static List<List<Coordinate>> readPolygon(JsonNode rings) {
    if (!rings.isArray() || rings.isEmpty()) {
      throw new IllegalArgumentException("polygon has no rings");
    }
    List<List<Coordinate>> out = new ArrayList<>();
    for (JsonNode ring : rings) {
      List<Coordinate> points = new ArrayList<>();
      for (JsonNode pos : ring) {
        if (!pos.isArray() || pos.size() < 2 || !pos.get(0).isNumber() || !pos.get(1).isNumber()) {
          throw new IllegalArgumentException("position is not [number, number]");
        }
        points.add(new Coordinate(pos.get(0).asDouble(), pos.get(1).asDouble()));
      }
      out.add(points);
    }
    return out;
  }

  /**
   * GeoJSON is [lon, lat]. If every position of the feature is outside New Zealand as written but
   * inside it when swapped, the publisher wrote [lat, lon]: swap them. Mixed results are rejected.
   */
  private static boolean fixAxisOrder(
      List<List<List<Coordinate>>> polygons, String ref, IssueLog log) {
    boolean allAsWritten = true;
    boolean allSwapped = true;
    for (List<List<Coordinate>> rings : polygons) {
      for (List<Coordinate> ring : rings) {
        for (Coordinate c : ring) {
          GeoPoint p = new GeoPoint(c.y, c.x);
          allAsWritten &= p.isInNewZealand();
          allSwapped &= p.swapped().isInNewZealand();
        }
      }
    }
    if (allAsWritten) {
      return true;
    }
    if (allSwapped) {
      for (List<List<Coordinate>> rings : polygons) {
        for (List<Coordinate> ring : rings) {
          for (Coordinate c : ring) {
            double x = c.x;
            c.x = c.y;
            c.y = x;
          }
        }
      }
      log.warn(
          ref,
          "AXIS_ORDER_SWAPPED",
          "All coordinates were [lat, lon] instead of GeoJSON [lon, lat]; swapped in code.");
      return true;
    }
    log.error(ref, "COORDINATES_OUTSIDE_NZ", "Zone skipped: coordinates are not in New Zealand.");
    return false;
  }

  private LinearRing toRing(List<Coordinate> points, String ref, IssueLog log) {
    List<Coordinate> ring = new ArrayList<>(points);
    if (ring.size() >= 3 && !ring.get(0).equals2D(ring.get(ring.size() - 1))) {
      ring.add(new Coordinate(ring.get(0)));
      log.warn(ref, "RING_NOT_CLOSED", "Ring was not closed; first point appended in code.");
    }
    if (ring.size() < 4) {
      return null;
    }
    return factory.createLinearRing(ring.toArray(Coordinate[]::new));
  }

  /** The geometry with every interior ring (hole) filled in. */
  private Geometry outerShell(Geometry geometry) {
    List<Polygon> shells = new ArrayList<>();
    for (int i = 0; i < geometry.getNumGeometries(); i++) {
      Geometry part = geometry.getGeometryN(i);
      if (part instanceof Polygon p) {
        shells.add(factory.createPolygon(p.getExteriorRing().getCoordinates()));
      }
    }
    return shells.size() == 1
        ? shells.get(0)
        : factory.createMultiPolygon(shells.toArray(Polygon[]::new));
  }
}
