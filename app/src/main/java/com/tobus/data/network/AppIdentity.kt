package com.tobus.data.network

import com.tobus.BuildConfig

/**
 * How ToBus introduces itself to every transport service, with a page where its author can be reached.
 *
 * Until 1.1.0 some requests claimed to come from a browser or from the GTT and MaTO websites (`Origin`, `Referer`).
 * It was useless: on 25/12/2026 the answers were identical without it (263 live messages and 29 vehicles on two MaTO
 * connections opened together, 4 stop boards from GTT and 4 from MaTO). Do not bring it back: a service that refuses
 * ToBus has the right to.
 */
internal const val TOBUS_USER_AGENT =
    "ToBusTorino/${BuildConfig.VERSION_NAME} (+https://github.com/${BuildConfig.GITHUB_REPO})"
