package com.dogGetDrunk.meetjyou.terms

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotStartWith
import io.kotest.matchers.string.shouldStartWith

/**
 * The guarantee that an upload PAR can never target published content rests on these namespaces
 * never overlapping, whatever version string an admin sends.
 */
class TermsContentKeysTest : BehaviorSpec({
    val versions = listOf("1.0", "", "../x", "../../published/x", "staging", "2.0/../../age/v1.0")

    given("스테이징 키") {
        `when`("모든 타입과 임의의 버전 문자열로 만들면") {
            then("항상 스테이징 루트 아래에 있고 게시 루트나 기존 게시 키 공간에 들어가지 않는다") {
                TermsType.entries.forEach { type ->
                    versions.forEach { version ->
                        val key = TermsContentKeys.staging(type, version)
                        key shouldStartWith TermsContentKeys.STAGING_ROOT
                        key shouldNotStartWith TermsContentKeys.PUBLISHED_ROOT
                        TermsType.entries.forEach { other -> key shouldNotStartWith "${other.objectKeyPrefix}/" }
                    }
                }
            }
        }
    }

    given("게시 키와 기존 게시 키") {
        `when`("만들면") {
            then("스테이징 루트 아래에 있지 않다") {
                TermsContentKeys.newPublished() shouldStartWith TermsContentKeys.PUBLISHED_ROOT
                TermsContentKeys.newPublished() shouldNotStartWith TermsContentKeys.STAGING_ROOT
                TermsType.entries.forEach { type ->
                    versions.forEach { version ->
                        type.toObjectKey(version) shouldNotStartWith TermsContentKeys.STAGING_ROOT
                        type.toObjectKey(version) shouldNotStartWith TermsContentKeys.PUBLISHED_ROOT
                    }
                }
            }

            then("호출할 때마다 다른 키가 나온다") {
                (TermsContentKeys.newPublished() == TermsContentKeys.newPublished()) shouldBe false
            }
        }
    }
})
