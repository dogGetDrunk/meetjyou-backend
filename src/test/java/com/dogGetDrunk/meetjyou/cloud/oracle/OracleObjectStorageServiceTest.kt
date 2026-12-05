package com.dogGetDrunk.meetjyou.cloud.oracle

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.config.OracleProps
import com.oracle.bmc.model.BmcException
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.requests.GetObjectRequest
import com.oracle.bmc.objectstorage.requests.ListObjectsRequest
import com.oracle.bmc.objectstorage.requests.PutObjectRequest
import com.oracle.bmc.objectstorage.model.ListObjects
import com.oracle.bmc.objectstorage.model.ObjectSummary
import com.oracle.bmc.objectstorage.responses.ListObjectsResponse
import com.oracle.bmc.objectstorage.responses.CreatePreauthenticatedRequestResponse
import com.oracle.bmc.objectstorage.responses.GetObjectResponse
import com.oracle.bmc.objectstorage.responses.PutObjectResponse
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import java.io.ByteArrayInputStream

class OracleObjectStorageServiceTest : BehaviorSpec() {
    private val objectStorageClient = mockk<ObjectStorageClient>()
    private val props = OracleProps(
        bucketName = "test-bucket",
        namespace = "test-namespace",
        parExpirationMinutes = 60,
        region = "ap-seoul-1",
    )
    private val sut = OracleObjectStorageService(objectStorageClient, props)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }
        afterSpec { unmockkAll() }

        given("업로드 PAR을 요청하면") {
            `when`("createUploadPar를 호출하면") {
                then("PUT 메서드와 PAR URL을 반환한다") {
                    val par = mockk<PreauthenticatedRequest> {
                        every { accessUri } returns "/p/token/n/test-namespace/b/test-bucket/o/image/user/profile/x-original.jpg"
                    }
                    every { objectStorageClient.createPreauthenticatedRequest(any<CreatePreauthenticatedRequestRequest>()) } returns
                        mockk<CreatePreauthenticatedRequestResponse> { every { preauthenticatedRequest } returns par }

                    val result = sut.createUploadPar("image/user/profile/x-original.jpg")

                    result.httpMethod shouldBe "PUT"
                    result.url shouldBe "https://objectstorage.ap-seoul-1.oraclecloud.com/p/token/n/test-namespace/b/test-bucket/o/image/user/profile/x-original.jpg"
                }
            }
        }

        given("OCI가 PAR 발급에 실패하면") {
            `when`("createUploadPar를 호출하면") {
                then("일반 500이 아닌 이미지 저장소 장애(ExternalServiceException, 503)로 던진다") {
                    every { objectStorageClient.createPreauthenticatedRequest(any<CreatePreauthenticatedRequestRequest>()) } throws
                        BmcException(503, "Service unavailable", "ServiceUnavailable", "req-id")

                    val e = shouldThrow<ExternalServiceException> { sut.createUploadPar("image/post/x-original.jpg") }
                    e.errorCode shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE
                }
            }
        }

        given("동일한 오브젝트 키로 다운로드 PAR을 반복 요청하면") {
            `when`("createDownloadPar를 두 번 호출하면") {
                then("두 번째 호출은 캐시를 사용하고 OCI를 다시 호출하지 않는다") {
                    val par = mockk<PreauthenticatedRequest> { every { accessUri } returns "/p/token/download" }
                    every { objectStorageClient.createPreauthenticatedRequest(any<CreatePreauthenticatedRequestRequest>()) } returns
                        mockk<CreatePreauthenticatedRequestResponse> { every { preauthenticatedRequest } returns par }

                    val first = sut.createDownloadPar("image/post/x-original.jpg")
                    val second = sut.createDownloadPar("image/post/x-original.jpg")

                    first shouldBe second
                    verify(exactly = 1) { objectStorageClient.createPreauthenticatedRequest(any<CreatePreauthenticatedRequestRequest>()) }
                }
            }
        }

        given("오브젝트를 정상적으로 삭제할 수 있을 때") {
            `when`("deleteObject를 호출하면") {
                then("true를 반환한다") {
                    every { objectStorageClient.deleteObject(any<DeleteObjectRequest>()) } returns mockk(relaxed = true)

                    val result = sut.deleteObject("image/post/x-original.jpg")

                    result shouldBe true
                }
            }
        }

        given("오브젝트 삭제 중 예외가 발생하면") {
            `when`("deleteObject를 호출하면") {
                then("예외를 삼키고 false를 반환한다") {
                    every { objectStorageClient.deleteObject(any<DeleteObjectRequest>()) } throws
                        BmcException(500, "Internal error", "InternalError", "req-id")

                    val result = sut.deleteObject("image/post/x-original.jpg")

                    result shouldBe false
                }
            }
        }

        given("삭제할 오브젝트가 없으면") {
            `when`("deleteObject가 404를 받으면") {
                then("이미 삭제된 것으로 처리한다") {
                    every { objectStorageClient.deleteObject(any<DeleteObjectRequest>()) } throws
                        BmcException(404, "Not found", "ObjectNotFound", "req-id")

                    sut.deleteObject("image/post/missing.jpg") shouldBe true
                }
            }
        }

        given("오브젝트가 존재할 때") {
            `when`("getObjectContent를 호출하면") {
                then("바이트 배열을 반환한다") {
                    val content = "hello".toByteArray()
                    every { objectStorageClient.getObject(any<GetObjectRequest>()) } returns
                        mockk<GetObjectResponse> { every { inputStream } returns ByteArrayInputStream(content) }

                    val result = sut.getObjectContent("image/post/x-original.jpg")

                    result shouldBe content
                }
            }
        }

        given("오브젝트가 존재하지 않을 때 (404)") {
            `when`("getObjectContent를 호출하면") {
                then("null을 반환한다") {
                    every { objectStorageClient.getObject(any<GetObjectRequest>()) } throws
                        BmcException(404, "Not found", "ObjectNotFound", "req-id")

                    val result = sut.getObjectContent("image/post/missing.jpg")

                    result shouldBe null
                }
            }
        }

        given("오브젝트 조회 중 404가 아닌 오류가 발생하면") {
            `when`("getObjectContent를 호출하면") {
                then("일반 500이 아닌 저장소 장애(ExternalServiceException, 503)로 던진다") {
                    every { objectStorageClient.getObject(any<GetObjectRequest>()) } throws
                        BmcException(500, "Internal error", "InternalError", "req-id")

                    val e = shouldThrow<ExternalServiceException> {
                        sut.getObjectContent("image/post/x-original.jpg")
                    }
                    e.errorCode shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE
                }
            }
        }

        given("오브젝트를 조건부로 저장하면") {
            `when`("putObjectIfAbsent를 호출하면") {
                then("If-None-Match: * 와 길이, 콘텐츠 타입을 붙여 바이트를 그대로 보낸다") {
                    val request = slot<PutObjectRequest>()
                    val content = "<html>terms</html>".toByteArray()
                    every { objectStorageClient.putObject(capture(request)) } returns
                        PutObjectResponse.builder().build()

                    sut.putObjectIfAbsent("terms/published/a.html", content, "text/html; charset=utf-8")

                    request.captured.objectName shouldBe "terms/published/a.html"
                    request.captured.bucketName shouldBe "test-bucket"
                    request.captured.namespaceName shouldBe "test-namespace"
                    request.captured.ifNoneMatch shouldBe "*"
                    request.captured.contentType shouldBe "text/html; charset=utf-8"
                    request.captured.contentLength shouldBe content.size.toLong()
                    request.captured.putObjectBody.readBytes() shouldBe content
                }
            }
        }

        given("같은 키에 이미 오브젝트가 있어 OCI가 412를 돌려주면") {
            `when`("putObjectIfAbsent를 호출하면") {
                then("덮어쓰지 않고 저장소 장애(ExternalServiceException, 503)로 던진다") {
                    every { objectStorageClient.putObject(any<PutObjectRequest>()) } throws
                        BmcException(412, "Precondition failed", "IfNoneMatchFailed", "req-id")

                    val e = shouldThrow<ExternalServiceException> {
                        sut.putObjectIfAbsent("terms/published/a.html", byteArrayOf(1), "text/html")
                    }
                    e.errorCode shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE
                    verify(exactly = 1) { objectStorageClient.putObject(any<PutObjectRequest>()) }
                }
            }
        }

        given("저장 중 OCI가 다른 오류를 돌려주면") {
            `when`("putObjectIfAbsent를 호출하면") {
                then("저장소 장애(ExternalServiceException, 503)로 던진다") {
                    every { objectStorageClient.putObject(any<PutObjectRequest>()) } throws
                        BmcException(500, "Internal error", "InternalError", "req-id")

                    val e = shouldThrow<ExternalServiceException> {
                        sut.putObjectIfAbsent("terms/published/a.html", byteArrayOf(1), "text/html")
                    }
                    e.errorCode shouldBe ErrorCode.IMAGE_STORAGE_UNAVAILABLE
                }
            }
        }

        given("접두사로 오브젝트 목록을 요청하면") {
            `when`("listObjectNames를 호출하면") {
                then("prefix, start, 페이지 상한, name 필드만 요청하고 이름과 다음 시작점을 그대로 돌려준다") {
                    val request = slot<ListObjectsRequest>()
                    val listed = ListObjects.builder()
                        .objects(listOf(ObjectSummary.builder().name("image/party/a-original.jpg").build()))
                        .nextStartWith("image/party/b-original.jpg")
                        .build()
                    every { objectStorageClient.listObjects(capture(request)) } returns
                        ListObjectsResponse.builder().listObjects(listed).build()

                    val page = sut.listObjectNames("image/party/", "image/party/0")

                    page.names shouldBe listOf("image/party/a-original.jpg")
                    page.nextStart shouldBe "image/party/b-original.jpg"
                    request.captured.namespaceName shouldBe "test-namespace"
                    request.captured.bucketName shouldBe "test-bucket"
                    request.captured.prefix shouldBe "image/party/"
                    request.captured.start shouldBe "image/party/0"
                    request.captured.limit shouldBe 1000
                    request.captured.fields shouldBe "name"
                }
            }
            `when`("마지막 페이지면") {
                then("다음 시작점이 null이다") {
                    val empty = ListObjects.builder().objects(emptyList()).build()
                    every { objectStorageClient.listObjects(any<ListObjectsRequest>()) } returns
                        ListObjectsResponse.builder().listObjects(empty).build()

                    sut.listObjectNames("image/post/", null).nextStart shouldBe null
                }
            }
        }
    }
}
