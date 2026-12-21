package com.saipranava.claimlocator.api;

import com.saipranava.claimlocator.core.LocateResult;
import com.saipranava.claimlocator.core.geocode.AddressCandidate;
import com.saipranava.claimlocator.core.geocode.GeocodeStatus;
import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.repairer.RankedRepairer;
import java.util.List;

/**
 * Response body of {@code POST /v1/locate}. Follows the brief's suggested shape, with additions:
 * {@code address.status} and {@code candidates} (so an unconfirmed match is explicit and the UI can
 * ask "did you mean"), {@code zone.reason} / {@code zone.tiedZoneIds} (why a zone was or was not
 * chosen), {@code repairers[].phone}, and {@code dataVersion}.
 */
public record LocateResponse(
    String requestId,
    String dataVersion,
    Address address,
    List<Candidate> candidates,
    Location location,
    Zone zone,
    List<Repairer> repairers) {

  public record Address(String input, String status, String matched, Double confidence) {}

  public record Candidate(String address, double confidence) {}

  public record Location(double lat, double lon) {}

  public record Zone(
      String status, String id, String name, String reason, List<String> tiedZoneIds) {}

  public record Repairer(String id, String name, double distanceKm, String phone) {}

  static LocateResponse from(String requestId, String dataVersion, String input, LocateResult r) {
    var geo = r.geocode();
    boolean confirmed = geo.status() == GeocodeStatus.CONFIRMED;

    Address address =
        new Address(
            input,
            geo.status().name(),
            confirmed ? geo.best().address().fullAddress() : null,
            geo.best() == null ? null : geo.best().confidence());

    List<Candidate> candidates =
        confirmed ? List.of() : geo.candidates().stream().map(LocateResponse::candidate).toList();

    Location location = null;
    Zone zone = null;
    if (confirmed) {
      GeoPoint p = geo.best().address().location();
      location = new Location(round(p.lat(), 6), round(p.lon(), 6));
      var z = r.zone();
      zone =
          new Zone(
              z.status().name(),
              z.zone() == null ? null : z.zone().id(),
              z.zone() == null ? null : z.zone().name(),
              z.reason(),
              z.tiedZoneIds());
    }

    List<Repairer> repairers = r.repairers().stream().map(LocateResponse::repairer).toList();
    return new LocateResponse(
        requestId, dataVersion, address, candidates, location, zone, repairers);
  }

  private static Candidate candidate(AddressCandidate c) {
    return new Candidate(c.address().fullAddress(), c.confidence());
  }

  private static Repairer repairer(RankedRepairer r) {
    return new Repairer(
        r.repairer().id(), r.repairer().name(), round(r.distanceKm(), 2), r.repairer().phone());
  }

  private static double round(double v, int places) {
    double f = Math.pow(10, places);
    return Math.round(v * f) / f;
  }
}
