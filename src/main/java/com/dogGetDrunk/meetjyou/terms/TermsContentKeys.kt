package com.dogGetDrunk.meetjyou.terms

import java.util.UUID

/**
 * Object keys for terms content, in namespaces that never overlap:
 * - staging: the only keys an upload PAR is ever issued for; an admin may overwrite them freely
 * - published: written once by the server at publish time with If-None-Match, never handed out
 *   as an upload target, so the content a user consented to cannot change afterwards
 * - legacy (`TermsType.toObjectKey`): what rows published before the split point at; no PAR is
 *   issued for them any more
 * The split holds by literal prefix whatever the version string is: OCI object names are flat.
 */
object TermsContentKeys {
    const val ROOT = "terms/"
    const val STAGING_ROOT = "${ROOT}staging/"
    const val PUBLISHED_ROOT = "${ROOT}published/"
    private const val HTML_SUFFIX = ".html"

    fun staging(type: TermsType, version: String): String =
        "$STAGING_ROOT${type.objectKeyPrefix.removePrefix(ROOT)}/v$version$HTML_SUFFIX"

    fun newPublished(): String = "$PUBLISHED_ROOT${UUID.randomUUID()}$HTML_SUFFIX"
}
