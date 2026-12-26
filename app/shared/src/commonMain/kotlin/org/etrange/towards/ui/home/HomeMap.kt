package org.etrange.towards.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.etrange.towards.data.decodeCoordinates
import org.etrange.towards.domain.model.Coordinate
import org.etrange.towards.domain.model.JourneyLeg
import org.etrange.towards.ui.parseHexColor
import org.etrange.towards.ui.trip.isStreetMode
import org.maplibre.compose.camera.CameraAnimation
import org.maplibre.compose.camera.CameraFit
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.DpPadding
import org.maplibre.compose.expression.dsl.asString
import org.maplibre.compose.expression.dsl.const
import org.maplibre.compose.expression.dsl.feature
import org.maplibre.compose.expression.dsl.format
import org.maplibre.compose.expression.dsl.span
import org.maplibre.compose.expression.dsl.textOffset
import org.maplibre.compose.expression.value.LineCap
import org.maplibre.compose.expression.value.LineJoin
import org.maplibre.compose.expression.value.SymbolAnchor
import org.maplibre.compose.layer.CircleLayer
import org.maplibre.compose.layer.LineLayer
import org.maplibre.compose.layer.SymbolLayer
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.overlay.LocalViewportInsets
import org.maplibre.compose.source.GeoJsonData
import org.maplibre.compose.source.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.Geometry
import org.maplibre.spatialk.geojson.LineString
import org.maplibre.spatialk.geojson.Point
import org.maplibre.spatialk.geojson.Position
import kotlinx.coroutines.delay
import org.etrange.towards.ui.home.nearby.LinePreview
import org.etrange.towards.ui.home.nearby.LinePreviewStop
import org.etrange.towards.domain.model.nearby.haversineMeters
import towards.app.shared.generated.resources.Res
import kotlin.time.Duration.Companion.milliseconds

private val DefaultMapCenter = Coordinate(latitude = 50.8503, longitude = 4.3517)
private const val DefaultZoom = 15.0
private const val LinePreviewZoom = 14.5
private const val FocusStopZoom = 16.0
private const val UserLocationOriginOverlapMeters = 30

@Composable
fun HomeMap(
    center: Coordinate?,
    modifier: Modifier = Modifier,
    userLocation: Coordinate? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    routeLegs: List<JourneyLeg> = emptyList(),
    origin: Coordinate? = null,
    destination: Coordinate? = null,
    fitRoute: Boolean = false,
    followCenter: Boolean = true,
    linePreview: LinePreview? = null,
    holdingLinePreview: Boolean = false,
    focusStop: Coordinate? = null,
    onUserMovedCamera: () -> Unit = {},
    onMapCameraIdle: (Coordinate) -> Unit = {},
) {
    if (LocalInspectionMode.current) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Map preview",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        return
    }

    val target = center ?: DefaultMapCenter
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val styleUri = remember(darkTheme) {
        Res.getUri(
            if (darkTheme) "files/towards_map_dark.json" else "files/towards_map_light.json",
        )
    }
    var previousCenter by remember { mutableStateOf(center) }
    var previousFollowCenter by remember { mutableStateOf(followCenter) }
    val cameraTopPadding = contentPadding.calculateTopPadding()
    val cameraBottomPadding = contentPadding.calculateBottomPadding()
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    val routeSignature = remember(routeLegs) {
        routeLegs.joinToString("|") { leg ->
            "${leg.startTime}:${leg.to.name}:${leg.geometry?.points.orEmpty().take(24)}"
        }
    }
    val previewLayers = remember(linePreview) { linePreview?.toPreviewLayers() }
    val cameraTarget = focusStop ?: linePreview?.stop
    val previewZoom = when {
        focusStop != null -> FocusStopZoom
        linePreview != null -> LinePreviewZoom
        else -> null
    }
    val previewShape = linePreview?.let { it.passed.size to it.ahead.size }

    val originDotColor = MaterialTheme.colorScheme.primary
    val originData = remember(origin?.latitude, origin?.longitude) {
        pointGeoJson(origin)
    }
    val destinationData = remember(destination?.latitude, destination?.longitude) {
        pointGeoJson(destination)
    }
    val walkColor = if (darkTheme) Color(0xFFD1D1D6) else Color(0xFF6E6E73)
    val casingColor = if (darkTheme) Color(0xFF1C1C1E) else Color.White
    val userPosition = remember(userLocation?.latitude, userLocation?.longitude) {
        userLocation?.let { Position(longitude = it.longitude, latitude = it.latitude) }
    }
    // When the trip starts at the user's position, the user marker already shows it.
    val originIsUserLocation = origin != null && userLocation != null &&
        haversineMeters(origin, userLocation) < UserLocationOriginOverlapMeters
    val destinationDotColor = MaterialTheme.colorScheme.error
    val transitFallbackColor = MaterialTheme.colorScheme.primary
    val passedColor = if (darkTheme) Color(0xFFAEAEB2) else Color(0xFF8E8E93)
    val previewColor = parseHexColor(linePreview?.routeColor) ?: transitFallbackColor
    val onUserMovedCameraState = rememberUpdatedState(onUserMovedCamera)
    val onMapCameraIdleState = rememberUpdatedState(onMapCameraIdle)
    val followLatitude = if (followCenter) target.latitude else null
    val followLongitude = if (followCenter) target.longitude else null

    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri(styleUri),
        initialCameraPosition = CameraPosition(
            center = Position(longitude = target.longitude, latitude = target.latitude),
            zoom = DefaultZoom,
        ),
    ) {
        routeLegs.forEachIndexed { index, leg ->
            key("route-leg-$index") {
                val positions = remember(leg) { legPositions(leg) }
                if (positions.size >= 2) {
                    val source = rememberGeoJsonSource(data = lineGeoJson(positions))
                    val street = leg.mode.isStreetMode()
                    val lineColor = if (street) {
                        walkColor
                    } else {
                        parseHexColor(leg.routeColor) ?: transitFallbackColor
                    }
                    LineLayer(
                        id = "route-leg-casing-$index",
                        source = source,
                    ) {
                        color = const(casingColor)
                        width = const(if (street) 6.dp else 8.dp)
                        cap = const(LineCap.Round)
                        join = const(LineJoin.Round)
                    }
                    if (street) {
                        LineLayer(
                            id = "route-leg-$index",
                            source = source,
                        ) {
                            color = const(lineColor)
                            width = const(3.dp)
                            cap = const(LineCap.Round)
                            join = const(LineJoin.Round)
                            dasharray = const(listOf(1.2f, 1.6f))
                        }
                    } else {
                        LineLayer(
                            id = "route-leg-$index",
                            source = source,
                        ) {
                            color = const(lineColor)
                            width = const(5.dp)
                            cap = const(LineCap.Round)
                            join = const(LineJoin.Round)
                        }
                    }
                }
            }
        }

        if (previewLayers != null) {
            key("line-preview") {
                val passedLine = previewLayers.passedLine
                if (passedLine != null) {
                    PreviewLine(
                        id = "line-preview-passed",
                        data = passedLine,
                        color = passedColor.copy(alpha = 0.5f),
                        casingColor = casingColor.copy(alpha = 0.5f),
                        width = 4.dp,
                        casingWidth = 6.dp,
                    )
                }
                val aheadLine = previewLayers.aheadLine
                if (aheadLine != null) {
                    PreviewLine(
                        id = "line-preview-ahead",
                        data = aheadLine,
                        color = previewColor,
                        casingColor = casingColor,
                        width = 6.dp,
                        casingWidth = 9.dp,
                    )
                }
                val passedStopsSource = rememberGeoJsonSource(data = previewLayers.passedStops)
                CircleLayer(
                    id = "line-preview-passed-stops",
                    source = passedStopsSource,
                ) {
                    color = const(passedColor)
                    radius = const(3.5.dp)
                }
                val upcomingSource = rememberGeoJsonSource(data = previewLayers.upcomingStops)
                CircleLayer(
                    id = "line-preview-stops",
                    source = upcomingSource,
                ) {
                    color = const(Color.White)
                    radius = const(5.dp)
                    strokeColor = const(previewColor)
                    strokeWidth = const(2.dp)
                }
                val terminusSource = rememberGeoJsonSource(data = previewLayers.terminusStops)
                CircleLayer(
                    id = "line-preview-terminus",
                    source = terminusSource,
                ) {
                    color = const(previewColor)
                    radius = const(6.dp)
                    strokeColor = const(Color.White)
                    strokeWidth = const(1.5.dp)
                }
                val stopSource = rememberGeoJsonSource(data = previewLayers.boarding)
                CircleLayer(
                    id = "line-preview-stop-halo",
                    source = stopSource,
                ) {
                    color = const(previewColor.copy(alpha = 0.2f))
                    radius = const(14.dp)
                }
                CircleLayer(
                    id = "line-preview-stop",
                    source = stopSource,
                ) {
                    color = const(previewColor)
                    radius = const(7.dp)
                    strokeColor = const(Color.White)
                    strokeWidth = const(2.dp)
                }
                val labelSource = rememberGeoJsonSource(data = previewLayers.labels)
                SymbolLayer(
                    id = "line-preview-labels",
                    source = labelSource,
                ) {
                    minZoom = 14.5f
                    textField = format(span(feature["name"].asString()))
                    textFont = const(listOf("Noto Sans Regular"))
                    textSize = const(11.sp)
                    textColor = const(if (darkTheme) Color.White else Color(0xFF1C1C1E))
                    textHaloColor = const(casingColor)
                    textHaloWidth = const(1.5.dp)
                    textAnchor = const(SymbolAnchor.Left)
                    textOffset = textOffset(0.8f.em, 0f.em)
                }
            }
        }

        if (origin != null && !originIsUserLocation) {
            val originSource = rememberGeoJsonSource(data = originData)
            CircleLayer(
                id = "trip-origin",
                source = originSource,
            ) {
                color = const(originDotColor)
                radius = const(7.dp)
                strokeColor = const(Color.White)
                strokeWidth = const(2.dp)
            }
        }
        if (destination != null) {
            val destinationSource = rememberGeoJsonSource(data = destinationData)
            CircleLayer(
                id = "trip-destination",
                source = destinationSource,
            ) {
                color = const(destinationDotColor)
                radius = const(7.dp)
                strokeColor = const(Color.White)
                strokeWidth = const(2.dp)
            }
        }
    }

    LaunchedEffect(mapState) {
        var gestureActive = false
        snapshotFlow { mapState.cameraMotion }
            .collect { motion ->
                if (motion.gestureInProgress) {
                    if (!gestureActive) {
                        gestureActive = true
                        onUserMovedCameraState.value()
                    }
                    return@collect
                }
                if (gestureActive && !motion.inProgress) {
                    gestureActive = false
                    val cameraCenter = mapState.cameraPosition.center
                    onMapCameraIdleState.value(
                        Coordinate(
                            latitude = cameraCenter.latitude,
                            longitude = cameraCenter.longitude,
                        ),
                    )
                }
            }
    }

    LaunchedEffect(
        followLatitude,
        followLongitude,
        cameraTopPadding,
        cameraBottomPadding,
        routeSignature,
        fitRoute,
        followCenter,
        cameraTarget?.latitude,
        cameraTarget?.longitude,
        previewZoom,
        previewShape,
        viewportHeightPx,
    ) {
        mapState.awaitViewport()
        // The sheet changes the map's height after this effect starts. Wait until that height
        // settles so the stop is framed in the map you actually see.
        val framed = cameraTarget
        val framedZoom = previewZoom
        if (framedZoom != null) {
            if (viewportHeightPx == 0) return@LaunchedEffect
            delay(80.milliseconds)
        }
        if (framed != null && framedZoom != null) {
            mapState.animateCamera(
                update = CameraPosition(
                    center = Position(longitude = framed.longitude, latitude = framed.latitude),
                    zoom = framedZoom,
                    bearing = mapState.cameraPosition.bearing,
                    pitch = mapState.cameraPosition.pitch,
                ).toCameraUpdate(),
                animation = CameraAnimation.Ease.Standard,
            )
            return@LaunchedEffect
        }
        val bounds = if (fitRoute) routeBoundingBox(routeLegs) else null
        if (bounds != null) {
            mapState.animateCameraToBounds(
                boundingBox = bounds,
                fit = CameraFit(
                    margin = DpPadding(
                        left = 28.dp,
                        top = cameraTopPadding + 16.dp,
                        right = 28.dp,
                        bottom = cameraBottomPadding + 16.dp,
                    ),
                ),
                animation = CameraAnimation.Ease.Standard,
            )
            return@LaunchedEffect
        }
        if (!followCenter) {
            previousCenter = center
            previousFollowCenter = false
            return@LaunchedEffect
        }
        val finalPosition = CameraPosition(
            center = Position(longitude = target.longitude, latitude = target.latitude),
            zoom = DefaultZoom,
            bearing = mapState.cameraPosition.bearing,
            pitch = mapState.cameraPosition.pitch,
        )
        val isFirstRealCenter = previousCenter == null && center != null
        val paddingOnlyChange = previousCenter == center && previousFollowCenter
        val resumedFollow = followCenter && !previousFollowCenter
        previousCenter = center
        previousFollowCenter = followCenter
        if (isFirstRealCenter || (paddingOnlyChange && !resumedFollow)) {
            mapState.animateCamera(
                update = finalPosition.toCameraUpdate(),
                animation = CameraAnimation.Ease { duration = 0.milliseconds },
            )
        } else {
            mapState.animateCamera(
                update = finalPosition.toCameraUpdate(),
                animation = CameraAnimation.Ease.Standard,
            )
        }
    }

    MaplibreMap(
        modifier = modifier.onSizeChanged { viewportHeightPx = it.height },
        state = mapState,
        viewportInsets = contentPadding,
        overlay = {
            if (userPosition != null) {
                UserLocationMarker(modifier = Modifier.placedAt(userPosition, Alignment.Center))
            }
            if (!followCenter && !fitRoute && linePreview == null && !holdingLinePreview) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(LocalViewportInsets.current),
                    contentAlignment = Alignment.Center,
                ) {
                    MapCenterMarker()
                }
            }
        },
    )
}

internal fun routeBoundingBox(legs: List<JourneyLeg>): BoundingBox? =
    positionsBoundingBox(legs.flatMap { legPositions(it) })

private fun positionsBoundingBox(points: List<Position>): BoundingBox? {
    if (points.isEmpty()) return null
    var west = points.minOf { it.longitude }
    var east = points.maxOf { it.longitude }
    var south = points.minOf { it.latitude }
    var north = points.maxOf { it.latitude }
    if (west == east) {
        west -= 0.002
        east += 0.002
    }
    if (south == north) {
        south -= 0.002
        north += 0.002
    }
    return BoundingBox(west = west, south = south, east = east, north = north)
}

private fun List<Coordinate>.toPositions(): List<Position> =
    map { coordinate ->
        Position(longitude = coordinate.longitude, latitude = coordinate.latitude)
    }

private class PreviewLayers(
    val passedLine: GeoJsonData?,
    val aheadLine: GeoJsonData?,
    val passedStops: GeoJsonData,
    val upcomingStops: GeoJsonData,
    val terminusStops: GeoJsonData,
    val boarding: GeoJsonData,
    val labels: GeoJsonData,
)

private fun LinePreview.toPreviewLayers(): PreviewLayers {
    val passedStops = stops.filterNot { it.upcoming }
    val upcomingStops = stops.filter { it.upcoming && !it.current && !it.terminus }
    val terminusStops = stops.filter { it.terminus && !it.current }
    val boarding = stops.firstOrNull { it.current }?.coordinate ?: stop
    val labelStops = stops.filter { it.upcoming }
    return PreviewLayers(
        passedLine = passed.takeIf { it.size >= 2 }?.let { lineGeoJson(it.toPositions()) },
        aheadLine = ahead.takeIf { it.size >= 2 }?.let { lineGeoJson(it.toPositions()) },
        passedStops = pointsGeoJson(passedStops.map { it.coordinate }),
        upcomingStops = pointsGeoJson(upcomingStops.map { it.coordinate }),
        terminusStops = pointsGeoJson(terminusStops.map { it.coordinate }),
        boarding = pointGeoJson(boarding),
        labels = namedPointsGeoJson(labelStops),
    )
}

@Composable
private fun PreviewLine(
    id: String,
    data: GeoJsonData,
    color: Color,
    casingColor: Color,
    width: Dp,
    casingWidth: Dp,
) {
    val source = rememberGeoJsonSource(data = data)
    LineLayer(
        id = "$id-casing",
        source = source,
    ) {
        this.color = const(casingColor)
        this.width = const(casingWidth)
        cap = const(LineCap.Round)
        join = const(LineJoin.Round)
    }
    LineLayer(
        id = id,
        source = source,
    ) {
        this.color = const(color)
        this.width = const(width)
        cap = const(LineCap.Round)
        join = const(LineJoin.Round)
    }
}

private fun legPositions(leg: JourneyLeg): List<Position> {
    val decoded = leg.geometry?.decodeCoordinates().orEmpty()
    val coordinates = decoded.ifEmpty {
        listOf(leg.from.coordinate, leg.to.coordinate)
    }
    return coordinates.map { coordinate ->
        Position(longitude = coordinate.longitude, latitude = coordinate.latitude)
    }
}

private fun lineGeoJson(positions: List<Position>): GeoJsonData =
    GeoJsonData.Features(
        Feature(
            geometry = LineString(positions),
            properties = null,
        ),
    )

private fun namedPointsGeoJson(stops: List<LinePreviewStop>): GeoJsonData =
    GeoJsonData.Features(
        FeatureCollection<Geometry, JsonObject?>(
            stops.map { stop ->
                Feature(
                    geometry = Point(
                        longitude = stop.coordinate.longitude,
                        latitude = stop.coordinate.latitude,
                    ),
                    properties = buildJsonObject { put("name", stop.name) },
                )
            },
        ),
    )

private fun pointsGeoJson(coordinates: List<Coordinate>): GeoJsonData =
    GeoJsonData.Features(
        FeatureCollection<Geometry, JsonObject?>(
            coordinates.map { coordinate ->
                Feature(
                    geometry = Point(
                        longitude = coordinate.longitude,
                        latitude = coordinate.latitude,
                    ),
                    properties = null,
                )
            },
        ),
    )

private fun pointGeoJson(coordinate: Coordinate?): GeoJsonData =
    if (coordinate == null) {
        GeoJsonData.Features(FeatureCollection<Geometry, JsonObject?>(emptyList()))
    } else {
        GeoJsonData.Features(
            Feature(
                geometry = Point(
                    longitude = coordinate.longitude,
                    latitude = coordinate.latitude,
                ),
                properties = null,
            ),
        )
    }
