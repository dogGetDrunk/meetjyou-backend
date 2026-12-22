package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.GlobalExceptionHandler
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.web.PageableHandlerMethodArgumentResolver
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.util.UUID

/** Malformed path input on the post endpoints answers 400, never the 500 catch-all. */
class PostControllerBadInputTest : BehaviorSpec() {
    private val postService = mockk<PostService>()

    private val mockMvc = MockMvcBuilders
        .standaloneSetup(PostController(postService, mockk(), mockk()))
        .setCustomArgumentResolvers(PageableHandlerMethodArgumentResolver())
        .setControllerAdvice(GlobalExceptionHandler(mockk<DiscordAlertService>(relaxed = true)))
        .build()

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }
        afterSpec { unmockkAll() }

        given("GET /posts/author/{authorUuid} 호출 시") {
            `when`("작성자 값이 UUID 형식이 아니면") {
                then("500이 아니라 400 INVALID_INPUT_VALUE를 반환하고 서비스는 호출하지 않는다") {
                    mockMvc.get("/posts/author/not-a-uuid")
                        .andExpect {
                            status { isBadRequest() }
                            jsonPath("$.errorCode") { value(ErrorCode.INVALID_INPUT_VALUE.name) }
                        }
                    verify(exactly = 0) { postService.getPostsByHostUuid(any(), any()) }
                }
            }

            `when`("작성자 값이 올바른 UUID이면") {
                then("200이고 그 UUID로 서비스를 호출한다") {
                    val authorUuid = UUID.randomUUID()
                    every { postService.getPostsByHostUuid(authorUuid, any()) } returns
                        PageImpl(emptyList(), PageRequest.of(0, PAGE_SIZE), 0)

                    mockMvc.get("/posts/author/$authorUuid")
                        .andExpect { status { isOk() } }
                    verify(exactly = 1) { postService.getPostsByHostUuid(authorUuid, any()) }
                }
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 10
    }
}
