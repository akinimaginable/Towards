package org.etrange.towards.api.dto

import kotlin.time.Instant
import org.etrange.towards.domain.model.Coordinate
import org.etrange.towards.domain.model.EncodedPath
import org.etrange.towards.domain.model.GeocodeResult
import org.etrange.towards.domain.model.Itinerary
import org.etrange.towards.domain.model.JourneyLeg
import org.etrange.towards.domain.model.LocationKind
import org.etrange.towards.domain.model.Place
import org.etrange.towards.domain.model.StopTime
import org.etrange.towards.domain.model.StopTimes
import org.etrange.towards.domain.model.TransportMode
import org.etrange.towards.domain.model.TripPlan
import org.etrange.towards.domain.model.ensureUniqueIds
import org.etrange.towards.domain.model.nearby.NearbyDeparture
import org.etrange.towards.domain.model.nearby.NearbyStop
import org.etrange.towards.domain.model.nearby.TripDeparture

fun CoordinateDto.toDomain() = Coordinate(
    latitude = latitude,
    longitude = longitude,
    level = level,
)

fun PlaceDto.toDomain() = Place(
    id = id,
    name = name,
    coordinate = coordinate.toDomain(),
    parentId = parentId,
    timezone = timezone,
    platform = platform,
    arrival = arrival,
    departure = departure,
    modes = modes.mapNotNull { mode ->
        runCatching { TransportMode.valueOf(mode) }.getOrNull()
    }.toSet(),
)

fun StopTimeDto.toDomain() = StopTime(
    place = place.toDomain(),
    mode = runCatching { TransportMode.valueOf(mode) }.getOrDefault(TransportMode.OTHER),
    time = time,
    scheduledTime = scheduledTime,
    realTime = realTime,
    headsign = headsign,
    tripId = tripId,
    routeId = routeId,
    displayName = displayName,
    routeColor = routeColor,
    routeTextColor = routeTextColor,
    cancelled = cancelled,
)

fun StopTimesDto.toDomain() = StopTimes(
    place = place.toDomain(),
    events = events.mapNotNull { event -> runCatching { event.toDomain() }.getOrNull() },
    previousPageCursor = previousPageCursor,
    nextPageCursor = nextPageCursor,
)

fun EncodedPathDto.toDomain() = EncodedPath(
    points = points,
    precision = precision,
    length = length,
)

fun JourneyLegDto.toDomain() = JourneyLeg(
    mode = runCatching { TransportMode.valueOf(mode) }.getOrDefault(TransportMode.OTHER),
    from = from.toDomain(),
    to = to.toDomain(),
    startTime = startTime,
    endTime = endTime,
    scheduledStartTime = scheduledStartTime,
    scheduledEndTime = scheduledEndTime,
    durationSeconds = durationSeconds,
    realTime = realTime,
    routeId = routeId,
    tripId = tripId,
    displayName = displayName,
    headsign = headsign,
    agencyName = agencyName,
    routeColor = routeColor,
    routeTextColor = routeTextColor,
    distanceMeters = distanceMeters,
    geometry = geometry?.toDomain(),
    cancelled = cancelled,
    intermediateStops = intermediateStops.map { it.toDomain() },
)

fun ItineraryDto.toDomain() = Itinerary(
    id = id,
    durationSeconds = durationSeconds,
    startTime = startTime,
    endTime = endTime,
    transfers = transfers,
    legs = legs.map { it.toDomain() },
)

fun TripPlanDto.toDomain() = TripPlan(
    from = from.toDomain(),
    to = to.toDomain(),
    direct = direct.map { it.toDomain() },
    itineraries = itineraries.map { it.toDomain() },
    previousPageCursor = previousPageCursor,
    nextPageCursor = nextPageCursor,
)

fun List<GeocodeResultDto>.toGeocodeResults(): List<GeocodeResult> =
    mapNotNull { dto -> runCatching { dto.toDomain() }.getOrNull() }.ensureUniqueIds()

fun GeocodeResultDto.toDomain() = GeocodeResult(
    id = id,
    kind = LocationKind.entries.firstOrNull { it.name == kind } ?: LocationKind.PLACE,
    name = name,
    coordinate = coordinate.toDomain(),
    country = country,
    postalCode = postalCode,
    street = street,
    houseNumber = houseNumber,
    modes = modes.mapNotNull { mode ->
        runCatching { TransportMode.valueOf(mode) }.getOrNull()
    }.toSet(),
)

fun NearbyStopDto.toDomain(): NearbyStop? = runCatching {
    NearbyStop(
        id = id,
        name = name,
        coordinate = coordinate.toDomain(),
        distanceMeters = distanceMeters,
        departures = departures.mapNotNull { it.toDomain() },
    )
}.getOrNull()?.takeIf { it.departures.isNotEmpty() }

fun NearbyDepartureDto.toDomain(): NearbyDeparture? {
    val instant = runCatching { Instant.parse(time) }.getOrNull() ?: return null
    val trips = laterTrips.mapNotNull { it.toDomain() }
    return NearbyDeparture(
        id = id,
        tripId = tripId,
        lineName = lineName,
        headsign = headsign,
        mode = TransportMode.entries.firstOrNull { it.name == mode } ?: TransportMode.OTHER,
        routeColor = routeColor,
        routeTextColor = routeTextColor,
        time = instant,
        realTime = realTime,
        laterTimes = trips.map { it.time },
        laterTrips = trips,
        stopIds = stopIds.filter { it.isNotBlank() },
    )
}

private fun TripDepartureDto.toDomain(): TripDeparture? {
    if (tripId.isBlank()) return null
    val instant = runCatching { Instant.parse(time) }.getOrNull() ?: return null
    return TripDeparture(tripId = tripId, time = instant, realTime = realTime)
}
