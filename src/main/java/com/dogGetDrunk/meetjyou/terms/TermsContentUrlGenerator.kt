package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.terms.dto.TermsUploadPar

interface TermsContentUrlGenerator {
    fun generateDownloadPar(contentObjectKey: String): ParResponse

    fun generateUploadPar(type: TermsType, version: String): TermsUploadPar

    /**
     * Copies the staged content of [type] [version] to a new published key if its SHA-256 matches
     * [expectedHash], and returns that key. Returns null, writing nothing, when the staged object is
     * missing or its hash differs.
     */
    fun publishContent(type: TermsType, version: String, expectedHash: String): String?
}
