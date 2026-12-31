package com.tobus.ui.map.maplibre

import android.graphics.Bitmap
import com.tobus.data.model.settings.MapStyle
import com.tobus.ui.linepicker.icon
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/**
 * Adds a single curated Major Landmarks layer above the clean Turin vector basemap:
 * stations, hospitals, universities, stadiums, major parks, museums, castles, theatres, monuments.
 * Explicitly excludes retail shops, bakeries, bars, parking lots, and duplicate bus stops.
 */
internal fun installMajorLandmarksLayer(
    style: Style,
    mapStyle: MapStyle,
    density: Float,
    preRenderedLandmarks: Map<String, Bitmap>? = null,
) {
    val isDark = mapStyle.isDark

    registerLandmarkDotSprites(style, isDark = isDark, density = density, preRendered = preRenderedLandmarks)

    val haloColor = if (isDark) "rgba(10, 14, 22, 0.94)" else "rgba(248, 250, 253, 0.96)"

    val hasVectorSource = style.getSource(TurinVectorStyleBuilder.VECTOR_SOURCE_ID) != null
    if (hasVectorSource) {
        val landmarkClassFilter = Expression.any(
            Expression.eq(Expression.get("class"), Expression.literal("railway")),
            Expression.eq(Expression.get("class"), Expression.literal("hospital")),
            Expression.eq(Expression.get("class"), Expression.literal("university")),
            Expression.eq(Expression.get("class"), Expression.literal("college")),
            Expression.eq(Expression.get("class"), Expression.literal("stadium")),
            Expression.eq(Expression.get("class"), Expression.literal("park")),
            Expression.eq(Expression.get("class"), Expression.literal("museum")),
            Expression.eq(Expression.get("class"), Expression.literal("castle")),
            Expression.eq(Expression.get("class"), Expression.literal("monument")),
            Expression.eq(Expression.get("class"), Expression.literal("theatre")),
            Expression.eq(Expression.get("class"), Expression.literal("town_hall")),
            Expression.eq(Expression.get("class"), Expression.literal("attraction")),
            Expression.eq(Expression.get("class"), Expression.literal("library")),
        )
        val excludeSmallStops = Expression.all(
            Expression.neq(Expression.get("subclass"), Expression.literal("bus_stop")),
            Expression.neq(Expression.get("subclass"), Expression.literal("tram_stop")),
            // The metro has its own layer
            Expression.neq(Expression.get("subclass"), Expression.literal("subway")),
            Expression.neq(Expression.get("subclass"), Expression.literal("platform")),
            Expression.neq(Expression.get("subclass"), Expression.literal("parking")),
        )
        val nameExpr = Expression.coalesce(
            Expression.get("name:it"),
            Expression.get("name:latin"),
            Expression.get("name"),
            Expression.literal(""),
        )
        val rankNumberExpr = Expression.toNumber(
            Expression.coalesce(Expression.get("rank"), Expression.literal(99)),
        )

        val majorVectorCriteria = Expression.any(
            Expression.all(
                Expression.eq(Expression.get("class"), Expression.literal("railway")),
                Expression.eq(Expression.get("subclass"), Expression.literal("station")),
            ),
            Expression.eq(Expression.get("class"), Expression.literal("castle")),
            Expression.eq(Expression.get("class"), Expression.literal("university")),
            Expression.all(
                Expression.eq(Expression.get("class"), Expression.literal("museum")),
                Expression.lte(rankNumberExpr, Expression.literal(10)),
            ),
            Expression.all(
                Expression.eq(Expression.get("class"), Expression.literal("attraction")),
                Expression.lte(rankNumberExpr, Expression.literal(8)),
            ),
        )

        val notAlreadyCuratedFilter = Expression.match(
            Expression.downcase(nameExpr),
            Expression.literal(true),
            *Array(CURATED_EXCLUDED_VECTOR_POI_NAMES.size) { idx ->
                Expression.stop(CURATED_EXCLUDED_VECTOR_POI_NAMES[idx], false)
            },
        )

        val majorLandmarkFilter = Expression.all(
            Expression.has("name"),
            landmarkClassFilter,
            excludeSmallStops,
            notAlreadyCuratedFilter,
            majorVectorCriteria,
        )
        val minorLandmarkFilter = Expression.all(
            Expression.has("name"),
            landmarkClassFilter,
            excludeSmallStops,
            notAlreadyCuratedFilter,
            Expression.not(majorVectorCriteria),
        )

        val landmarkIconExpr = Expression.match(
            Expression.get("class"),
            Expression.literal(MapLibreTransitIds.LM_DEFAULT),
            Expression.stop("park", Expression.literal(NO_ICON)),
            Expression.stop("railway", Expression.literal(MapLibreTransitIds.LM_RAIL)),
            Expression.stop("hospital", Expression.literal(MapLibreTransitIds.LM_HOSPITAL)),
            Expression.stop("stadium", Expression.literal(MapLibreTransitIds.LM_STADIUM)),
            Expression.stop("university", Expression.literal(MapLibreTransitIds.LM_UNIVERSITY)),
            Expression.stop("college", Expression.literal(MapLibreTransitIds.LM_UNIVERSITY)),
            Expression.stop("library", Expression.literal(MapLibreTransitIds.LM_UNIVERSITY)),
            Expression.stop("museum", Expression.literal(MapLibreTransitIds.LM_CULTURE)),
            Expression.stop("castle", Expression.literal(MapLibreTransitIds.LM_CULTURE)),
            Expression.stop("monument", Expression.literal(MapLibreTransitIds.LM_CULTURE)),
            Expression.stop("theatre", Expression.literal(MapLibreTransitIds.LM_CULTURE)),
            Expression.stop("attraction", Expression.literal(MapLibreTransitIds.LM_CULTURE)),
            Expression.stop("town_hall", Expression.literal(MapLibreTransitIds.LM_CULTURE)),
        )
        val landmarkTextColorExpr = landmarkTextColor("class", railKey = "railway", mapStyle = mapStyle)

        if (style.getLayer(MapLibreTransitIds.METRO_STATIONS_LAYER) == null) {
            val metroLayer = SymbolLayer(MapLibreTransitIds.METRO_STATIONS_LAYER, TurinVectorStyleBuilder.VECTOR_SOURCE_ID)
                .withSourceLayer("poi")
                .withFilter(
                    Expression.all(
                        Expression.eq(Expression.get("class"), Expression.literal("railway")),
                        Expression.eq(Expression.get("subclass"), Expression.literal("subway")),
                    ),
                )
                .withProperties(
                    PropertyFactory.iconImage(MapLibreTransitIds.LM_METRO),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(12.2, 0.62f),
                            Expression.stop(15.5, 0.94f),
                        ),
                    ),
                    PropertyFactory.iconPadding(3f),
                    PropertyFactory.iconAllowOverlap(false),
                    // First where they are, and closer up what they are called. The plain name: the Italian one reads "stazione di Re Umberto"
                    PropertyFactory.textField(Expression.step(Expression.zoom(), Expression.literal(""), Expression.stop(14.0, Expression.get("name")))),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(11f),
                    PropertyFactory.textMaxWidth(8.5f),
                    PropertyFactory.textVariableAnchor(
                        arrayOf(
                            Property.TEXT_ANCHOR_LEFT,
                            Property.TEXT_ANCHOR_RIGHT,
                            Property.TEXT_ANCHOR_TOP,
                            Property.TEXT_ANCHOR_BOTTOM,
                        ),
                    ),
                    PropertyFactory.textJustify(Property.TEXT_JUSTIFY_AUTO),
                    PropertyFactory.textRadialOffset(0.95f),
                    PropertyFactory.textColor(if (isDark) "#E6EEF8" else "#1F2C3D"),
                    PropertyFactory.textHaloColor(haloColor),
                    PropertyFactory.textHaloWidth(1.7f),
                    PropertyFactory.textPadding(6f),
                    PropertyFactory.textOptional(true),
                    PropertyFactory.symbolSortKey(rankNumberExpr),
                )
            metroLayer.minZoom = 12.2f
            style.addLayer(metroLayer)
        }

        if (style.getLayer(MapLibreTransitIds.MINOR_LANDMARKS_LAYER) == null) {
            val minorLayer = SymbolLayer(
                MapLibreTransitIds.MINOR_LANDMARKS_LAYER,
                TurinVectorStyleBuilder.VECTOR_SOURCE_ID,
            )
                .withSourceLayer("poi")
                .withFilter(minorLandmarkFilter)
                .withProperties(
                    PropertyFactory.iconImage(landmarkIconExpr),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(15.4, 0.72f),
                            Expression.stop(17.5, 0.86f),
                        ),
                    ),
                    PropertyFactory.iconPadding(12f),
                    PropertyFactory.iconAllowOverlap(false),
                    PropertyFactory.textField(nameExpr),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(15.4, 10.2f),
                            Expression.stop(17.5, 11.4f),
                        ),
                    ),
                    PropertyFactory.textMaxWidth(8.5f),
                    PropertyFactory.textVariableAnchor(
                        arrayOf(
                            Property.TEXT_ANCHOR_TOP,
                            Property.TEXT_ANCHOR_BOTTOM,
                            Property.TEXT_ANCHOR_LEFT,
                            Property.TEXT_ANCHOR_RIGHT,
                        ),
                    ),
                    PropertyFactory.textRadialOffset(0.95f),
                    PropertyFactory.textColor(landmarkTextColorExpr),
                    PropertyFactory.textHaloColor(haloColor),
                    PropertyFactory.textHaloWidth(1.7f),
                    PropertyFactory.textPadding(14f),
                    PropertyFactory.textAllowOverlap(false),
                    PropertyFactory.textOptional(true),
                    PropertyFactory.symbolSortKey(rankNumberExpr),
                )
            minorLayer.minZoom = 16.0f
            style.addLayer(minorLayer)
        }

        if (style.getLayer(MapLibreTransitIds.MAJOR_LANDMARKS_LAYER) == null) {
            val majorLayer = SymbolLayer(
                MapLibreTransitIds.MAJOR_LANDMARKS_LAYER,
                TurinVectorStyleBuilder.VECTOR_SOURCE_ID,
            )
                .withSourceLayer("poi")
                .withFilter(majorLandmarkFilter)
                .withProperties(
                    PropertyFactory.iconImage(landmarkIconExpr),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(14.8, 0.84f),
                            Expression.stop(16.8, 0.98f),
                        ),
                    ),
                    PropertyFactory.iconPadding(9f),
                    PropertyFactory.iconAllowOverlap(false),
                    PropertyFactory.textField(nameExpr),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(14.8, 10.8f),
                            Expression.stop(16.8, 12.0f),
                        ),
                    ),
                    PropertyFactory.textMaxWidth(9.0f),
                    PropertyFactory.textVariableAnchor(
                        arrayOf(
                            Property.TEXT_ANCHOR_TOP,
                            Property.TEXT_ANCHOR_BOTTOM,
                            Property.TEXT_ANCHOR_LEFT,
                            Property.TEXT_ANCHOR_RIGHT,
                        ),
                    ),
                    PropertyFactory.textRadialOffset(0.95f),
                    PropertyFactory.textColor(landmarkTextColorExpr),
                    PropertyFactory.textHaloColor(haloColor),
                    PropertyFactory.textHaloWidth(1.8f),
                    PropertyFactory.textPadding(10f),
                    PropertyFactory.textAllowOverlap(false),
                    PropertyFactory.textOptional(false),
                    PropertyFactory.symbolSortKey(rankNumberExpr),
                )
            majorLayer.minZoom = 14.8f
            style.addLayer(majorLayer)
        }
    }

    if (style.getSource(MapLibreTransitIds.CURATED_LANDMARKS_SOURCE) == null) {
        style.addSource(
            GeoJsonSource(
                MapLibreTransitIds.CURATED_LANDMARKS_SOURCE,
                buildCuratedTurinLandmarksFeatureCollection(),
            ),
        )
    }

    val curatedIconExpr = Expression.match(
        Expression.coalesce(Expression.get("icon"), Expression.get("kind")),
        Expression.literal(MapLibreTransitIds.LM_DEFAULT),
        Expression.stop("mole", Expression.literal(MapLibreTransitIds.LM_MOLE)),
        Expression.stop("rail", Expression.literal(MapLibreTransitIds.LM_RAIL)),
        Expression.stop("park", Expression.literal(NO_ICON)),
        Expression.stop("piazza", Expression.literal(NO_ICON)),
        Expression.stop("culture", Expression.literal(MapLibreTransitIds.LM_CULTURE)),
        Expression.stop("university", Expression.literal(MapLibreTransitIds.LM_UNIVERSITY)),
        Expression.stop("hospital", Expression.literal(MapLibreTransitIds.LM_HOSPITAL)),
        Expression.stop("stadium", Expression.literal(MapLibreTransitIds.LM_STADIUM)),
    )
    val secondaryIconSizeExpr = Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        Expression.stop(12.5, 0.80f),
        Expression.stop(15.0, 0.96f),
    )
    val primaryIconSizeExpr = Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        Expression.stop(11.2, 0.84f),
        Expression.stop(14.2, 1.02f),
    )
    val curatedTextColorExpr = landmarkTextColor("kind", railKey = "rail", mapStyle = mapStyle)

    for ((layerId, tier, fromZoom) in CURATED_CLOSER_TIERS) {
        if (style.getLayer(layerId) != null) continue
        val secondaryLayer = SymbolLayer(
            layerId,
            MapLibreTransitIds.CURATED_LANDMARKS_SOURCE,
        )
            .withFilter(Expression.eq(Expression.get("tier"), Expression.literal(tier)))
            .withProperties(
                PropertyFactory.iconImage(curatedIconExpr),
                PropertyFactory.iconSize(secondaryIconSizeExpr),
                PropertyFactory.iconPadding(5f),
                PropertyFactory.iconAllowOverlap(false),
                PropertyFactory.textField(Expression.get("name")),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(12.5, 10.6f),
                        Expression.stop(14.8, 12.0f),
                        Expression.stop(17.5, 12.8f),
                    ),
                ),
                PropertyFactory.textMaxWidth(9.5f),
                PropertyFactory.textVariableAnchor(
                    arrayOf(
                        Property.TEXT_ANCHOR_TOP,
                        Property.TEXT_ANCHOR_BOTTOM,
                        Property.TEXT_ANCHOR_LEFT,
                        Property.TEXT_ANCHOR_RIGHT,
                    ),
                ),
                PropertyFactory.textRadialOffset(0.95f),
                PropertyFactory.textColor(curatedTextColorExpr),
                PropertyFactory.textHaloColor(haloColor),
                PropertyFactory.textHaloWidth(1.9f),
                PropertyFactory.textPadding(5f),
                PropertyFactory.textAllowOverlap(false),
                PropertyFactory.textOptional(false),
                PropertyFactory.symbolSortKey(Expression.toNumber(Expression.get("priority"))),
            )
        secondaryLayer.minZoom = fromZoom
        style.addLayer(secondaryLayer)
    }

    if (style.getLayer(MapLibreTransitIds.CURATED_LANDMARKS_PRIMARY_LAYER) == null) {
        val primaryLayer = SymbolLayer(
            MapLibreTransitIds.CURATED_LANDMARKS_PRIMARY_LAYER,
            MapLibreTransitIds.CURATED_LANDMARKS_SOURCE,
        )
            .withFilter(Expression.eq(Expression.get("tier"), Expression.literal(1)))
            .withProperties(
                PropertyFactory.iconImage(curatedIconExpr),
                PropertyFactory.iconSize(primaryIconSizeExpr),
                PropertyFactory.iconPadding(4f),
                PropertyFactory.iconAllowOverlap(false),
                PropertyFactory.textField(Expression.get("name")),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(11.2, 10.8f),
                        Expression.stop(13.8, 12.0f),
                        Expression.stop(16.8, 13.0f),
                    ),
                ),
                PropertyFactory.textMaxWidth(10.0f),
                PropertyFactory.textVariableAnchor(
                    arrayOf(
                        Property.TEXT_ANCHOR_TOP,
                        Property.TEXT_ANCHOR_BOTTOM,
                        Property.TEXT_ANCHOR_LEFT,
                        Property.TEXT_ANCHOR_RIGHT,
                    ),
                ),
                PropertyFactory.textRadialOffset(
                    Expression.match(
                        Expression.get("icon"),
                        Expression.literal(DEFAULT_LANDMARK_TEXT_RADIAL_OFFSET),
                        Expression.stop("mole", Expression.literal(MOLE_TEXT_RADIAL_OFFSET)),
                    ),
                ),
                PropertyFactory.textColor(curatedTextColorExpr),
                PropertyFactory.textHaloColor(haloColor),
                PropertyFactory.textHaloWidth(2.0f),
                PropertyFactory.textPadding(4f),
                PropertyFactory.textAllowOverlap(false),
                PropertyFactory.textOptional(false),
                PropertyFactory.symbolSortKey(Expression.toNumber(Expression.get("priority"))),
            )
        primaryLayer.minZoom = 11.2f
        style.addLayer(primaryLayer)
    }
}

/** The curated places that come up while getting closer: layer, tier, first zoom. The nearest are added first, so the others win the room. */
private val CURATED_CLOSER_TIERS = listOf(
    Triple(MapLibreTransitIds.CURATED_LANDMARKS_NEAR_LAYER, 3, 13.7f),
    Triple(MapLibreTransitIds.CURATED_LANDMARKS_SECONDARY_LAYER, 2, 12.5f),
)

/** Parks and squares are only a name: the map already shows the green and the open space. */
private const val NO_ICON = ""

/** The badge says what a place is, so its name can stay calm: only parks and hospitals keep a hint of their colour. */
private fun landmarkTextColor(key: String, railKey: String, mapStyle: MapStyle): Expression {
    // Over a photograph a soft colour is lost: there the names are lighter
    val isPhoto = mapStyle == MapStyle.SATELLITE
    fun pick(photo: String, dark: String, light: String) = Expression.literal(if (isPhoto) photo else if (mapStyle.isDark) dark else light)
    return Expression.match(
        Expression.get(key),
        pick("#EDF2F9", "#C6D1E1", "#3C495C"),
        Expression.stop("park", pick("#C3EFD3", "#8CC9A6", "#2A6C47")),
        Expression.stop("hospital", pick("#FAD6DA", "#E8B4B9", "#96323F")),
        Expression.stop(railKey, pick("#FFFFFF", "#E6EEF8", "#1F2C3D")),
    )
}

/**
 * Quietly recedes decorative landmarks when a route or vehicle is actively focused so live
 * streets, transit lines, and buses always dominate without visual clutter.
 */
internal fun setMapDecorationsFocusMode(
    style: Style,
    isFocused: Boolean,
) {
    val primaryIconOp = if (isFocused) 0.78f else 1.0f
    val primaryTextOp = if (isFocused) 0.74f else 1.0f
    val secondaryIconOp = if (isFocused) 0.52f else 1.0f
    val secondaryTextOp = if (isFocused) 0.48f else 1.0f
    val vectorIconOp = if (isFocused) 0.44f else 1.0f
    val vectorTextOp = if (isFocused) 0.40f else 1.0f

    style.getLayer(MapLibreTransitIds.CURATED_LANDMARKS_PRIMARY_LAYER)?.setProperties(
        PropertyFactory.iconOpacity(primaryIconOp),
        PropertyFactory.textOpacity(primaryTextOp),
    )
    style.getLayer(MapLibreTransitIds.CURATED_LANDMARKS_SECONDARY_LAYER)?.setProperties(
        PropertyFactory.iconOpacity(secondaryIconOp),
        PropertyFactory.textOpacity(secondaryTextOp),
    )
    style.getLayer(MapLibreTransitIds.CURATED_LANDMARKS_NEAR_LAYER)?.setProperties(
        PropertyFactory.iconOpacity(secondaryIconOp),
        PropertyFactory.textOpacity(secondaryTextOp),
    )
    style.getLayer(MapLibreTransitIds.METRO_STATIONS_LAYER)?.setProperties(
        PropertyFactory.iconOpacity(primaryIconOp),
        PropertyFactory.textOpacity(primaryTextOp),
    )
    style.getLayer(MapLibreTransitIds.MAJOR_LANDMARKS_LAYER)?.setProperties(
        PropertyFactory.iconOpacity(vectorIconOp),
        PropertyFactory.textOpacity(vectorTextOp),
    )
    style.getLayer(MapLibreTransitIds.MINOR_LANDMARKS_LAYER)?.setProperties(
        PropertyFactory.iconOpacity(vectorIconOp),
        PropertyFactory.textOpacity(vectorTextOp),
    )
}

private data class CuratedTurinLandmark(
    val name: String,
    val lat: Double,
    val lon: Double,
    val kind: String,
    val tier: Int,
    val priority: Int,
    val icon: String? = null,
)

/**
 * Three steps, so that the map never fills up: with the whole city on screen only the few places everybody finds their way by (tier 1),
 * then the hospitals, squares and big parks (2), and the rest when looking at a district (3).
 */
private val CURATED_TURIN_LANDMARKS = listOf(
    CuratedTurinLandmark("Porta Nuova", 45.0625, 7.6789, "rail", tier = 1, priority = 1),
    CuratedTurinLandmark("Porta Susa", 45.0725, 7.6658, "rail", tier = 1, priority = 1),
    CuratedTurinLandmark("Mole Antonelliana", 45.0691, 7.6932, "culture", tier = 1, priority = 2, icon = "mole"),
    CuratedTurinLandmark("Palazzo Reale", 45.0727, 7.6860, "culture", tier = 2, priority = 4),
    CuratedTurinLandmark("Lingotto", 45.0310, 7.6661, "culture", tier = 2, priority = 4),
    CuratedTurinLandmark("Basilica di Superga", 45.0808, 7.7675, "culture", tier = 1, priority = 5),
    CuratedTurinLandmark("Piazza Castello", 45.0709, 7.6859, "piazza", tier = 2, priority = 2),
    CuratedTurinLandmark("Piazza Vittorio Veneto", 45.0649, 7.6952, "piazza", tier = 2, priority = 3),
    CuratedTurinLandmark("Piazza San Carlo", 45.0676, 7.6828, "piazza", tier = 2, priority = 4),
    CuratedTurinLandmark("Piazza Statuto", 45.0767, 7.6701, "piazza", tier = 2, priority = 4),
    CuratedTurinLandmark("Parco del Valentino", 45.0524, 7.6849, "park", tier = 1, priority = 2),
    CuratedTurinLandmark("Parco della Pellerina", 45.0867, 7.6389, "park", tier = 1, priority = 3),
    CuratedTurinLandmark("Parco Ruffini", 45.0591, 7.6317, "park", tier = 2, priority = 3),
    CuratedTurinLandmark("Parco Dora", 45.0897, 7.6667, "park", tier = 2, priority = 3),
    CuratedTurinLandmark("Politecnico di Torino", 45.0625, 7.6622, "university", tier = 1, priority = 3),
    CuratedTurinLandmark("Campus Luigi Einaudi", 45.0739, 7.6997, "university", tier = 2, priority = 4),
    CuratedTurinLandmark("Palazzo Nuovo · UniTo", 45.0679, 7.6944, "university", tier = 2, priority = 5),
    CuratedTurinLandmark("Allianz Stadium", 45.1094, 7.6411, "stadium", tier = 1, priority = 3),
    CuratedTurinLandmark("Stadio Olimpico", 45.0417, 7.6500, "stadium", tier = 2, priority = 4),
    CuratedTurinLandmark("Ospedale Molinette", 45.0395, 7.6742, "hospital", tier = 1, priority = 4),

    CuratedTurinLandmark("Piazza Solferino", 45.0693, 7.6777, "piazza", tier = 3, priority = 6),
    CuratedTurinLandmark("Piazza Arbarello", 45.0730, 7.6752, "piazza", tier = 3, priority = 7),
    CuratedTurinLandmark("Piazza Bernini", 45.0758, 7.6558, "piazza", tier = 3, priority = 7),
    CuratedTurinLandmark("Piazza Sabotino", 45.0647, 7.6487, "piazza", tier = 3, priority = 7),
    CuratedTurinLandmark("Piazza Rivoli", 45.0756, 7.6444, "piazza", tier = 3, priority = 8),
    CuratedTurinLandmark("Piazza Massaua", 45.0744, 7.6203, "piazza", tier = 3, priority = 8),
    CuratedTurinLandmark("Piazza Carducci", 45.0421, 7.6706, "piazza", tier = 3, priority = 8),
    CuratedTurinLandmark("Piazza Bengasi", 45.0177, 7.6618, "piazza", tier = 3, priority = 7),
    CuratedTurinLandmark("Piazza Sofia", 45.0934, 7.7200, "piazza", tier = 3, priority = 7),
    CuratedTurinLandmark("Piazza Rebaudengo", 45.1030, 7.6945, "piazza", tier = 3, priority = 8),
    CuratedTurinLandmark("Piazza Gran Madre", 45.0625, 7.6998, "piazza", tier = 3, priority = 8),
    CuratedTurinLandmark("Museo Egizio", 45.0684, 7.6843, "culture", tier = 3, priority = 6),
    CuratedTurinLandmark("Palazzo Madama", 45.0709, 7.6858, "culture", tier = 3, priority = 8),
    CuratedTurinLandmark("Castello del Valentino", 45.0543, 7.6855, "culture", tier = 3, priority = 7),
    CuratedTurinLandmark("Villa della Regina", 45.0590, 7.7064, "culture", tier = 3, priority = 8),
    CuratedTurinLandmark("GAM · Arte Moderna", 45.0651, 7.6694, "culture", tier = 3, priority = 8),
    CuratedTurinLandmark("OGR Torino", 45.0666, 7.6608, "culture", tier = 3, priority = 8),
    CuratedTurinLandmark("MAUTO · Museo Auto", 45.0319, 7.6714, "culture", tier = 3, priority = 7),
    CuratedTurinLandmark("Inalpi Arena", 45.0417, 7.6522, "stadium", tier = 3, priority = 7),
    CuratedTurinLandmark("Giardini Reali", 45.0721, 7.6903, "park", tier = 3, priority = 7),
    CuratedTurinLandmark("Parco della Colletta", 45.0782, 7.7249, "park", tier = 3, priority = 7),
    CuratedTurinLandmark("Parco Rignon", 45.0436, 7.6371, "park", tier = 3, priority = 7),
    CuratedTurinLandmark("Parco Piazza d'Armi", 45.0440, 7.6529, "park", tier = 3, priority = 7),
    CuratedTurinLandmark("Parco della Tesoriera", 45.0761, 7.6384, "park", tier = 3, priority = 8),
    CuratedTurinLandmark("Parco Europa", 45.0309, 7.6842, "park", tier = 3, priority = 8),
    CuratedTurinLandmark("Parco Colonnetti", 45.0120, 7.6456, "park", tier = 3, priority = 8),
    CuratedTurinLandmark("UniTo · Economia", 45.0374, 7.6508, "university", tier = 3, priority = 7),
    CuratedTurinLandmark("Ospedale Mauriziano", 45.0518, 7.6656, "hospital", tier = 2, priority = 6),
    CuratedTurinLandmark("Ospedale CTO", 45.0333, 7.6746, "hospital", tier = 2, priority = 7),
    CuratedTurinLandmark("Ospedale Maria Vittoria", 45.0819, 7.6560, "hospital", tier = 2, priority = 7),
    CuratedTurinLandmark("Ospedale S. Giovanni Bosco", 45.0969, 7.7011, "hospital", tier = 2, priority = 7),
    CuratedTurinLandmark("Ospedale Martini", 45.0658, 7.6253, "hospital", tier = 2, priority = 8),
)

internal const val DEFAULT_LANDMARK_TEXT_RADIAL_OFFSET = 0.95f
internal const val MOLE_TEXT_RADIAL_OFFSET = 1.25f

internal fun landmarkTextRadialOffset(icon: String?): Float =
    if (icon == "mole") MOLE_TEXT_RADIAL_OFFSET else DEFAULT_LANDMARK_TEXT_RADIAL_OFFSET

internal val CURATED_EXCLUDED_VECTOR_POI_NAMES: List<String> = listOf(
    "torino porta nuova",
    "stazione di torino porta nuova",
    "porta nuova",
    "torino porta susa",
    "stazione di torino porta susa",
    "porta susa",
    "mole antonelliana",
    "palazzo reale",
    "palazzo reale di torino",
    "lingotto",
    "torino lingotto",
    "basilica di superga",
    "piazza castello",
    "piazza vittorio veneto",
    "piazza san carlo",
    "piazza statuto",
    "parco del valentino",
    "parco della pellerina",
    "parco ruffini",
    "parco dora",
    "politecnico di torino",
    "campus luigi einaudi",
    "palazzo nuovo",
    "allianz stadium",
    "juventus stadium",
    "stadio olimpico",
    "stadio olimpico grande torino",
    "inalpi arena",
    "pala alpitour",
    "palaalpitour",
    "ospedale molinette",
    "molinette",
    "ospedale mauriziano",
    "ospedale mauriziano umberto i",
    "ospedale cto",
    "cto",
    "centro traumatologico ortopedico",
    "ospedale maria vittoria",
    "ospedale san giovanni bosco",
    "ospedale giovanni bosco",
    "ospedale martini",
    "museo egizio",
    "museo nazionale del cinema",
    "palazzo madama",
    "castello del valentino",
    "villa della regina",
    "galleria civica d'arte moderna e contemporanea",
    "gam",
    "ogr",
    "ogr torino",
    "museo nazionale dell'automobile",
    "mauto",
    "giardini reali",
    "parco della colletta",
    "parco rignon",
    "parco cavalieri di vittorio veneto",
    "piazza d'armi",
    "parco della tesoriera",
    "parco europa",
    "parco colonnetti",
    "scuola di management ed economia",
    "università degli studi di torino - economia",
    "unito economia",
)

internal fun buildCuratedTurinLandmarksFeatureCollection(): FeatureCollection {
    val features = CURATED_TURIN_LANDMARKS.map { lm ->
        val f = Feature.fromGeometry(Point.fromLngLat(lm.lon, lm.lat))
        f.addStringProperty("name", lm.name)
        f.addStringProperty("kind", lm.kind)
        if (lm.icon != null) {
            f.addStringProperty("icon", lm.icon)
        }
        f.addNumberProperty("tier", lm.tier)
        f.addNumberProperty("priority", lm.priority)
        f
    }
    return FeatureCollection.fromFeatures(features)
}
