package com.dogGetDrunk.meetjyou.config

import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.messaging.support.ExecutorSubscribableChannel
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.ActiveProfiles
import java.util.concurrent.Executor

/**
 * Chat STOMP channels must run on their own executors. Boot wires the app's only AsyncTaskExecutor
 * bean into these channels, which once put chat on the two @Scheduled threads and made chat the first
 * API to fail under load. Beans are looked up by name and sizes asserted as literals so this file
 * also compiles, and fails on the executor comparison, before the dedicated executors exist.
 */
@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class ChatChannelExecutorIntegrationTest : BehaviorSpec() {

    @Autowired
    private lateinit var context: ApplicationContext

    private fun channelExecutor(channelBean: String): Executor? =
        context.getBean(channelBean, ExecutorSubscribableChannel::class.java).executor

    private fun chatExecutor(executorBean: String): ThreadPoolTaskExecutor =
        context.getBean(executorBean, ThreadPoolTaskExecutor::class.java)

    init {
        extensions(SpringExtension())

        given("채팅 수신과 송신 채널의 실행기는") {
            `when`("예약 작업 스케줄러와 비교하면") {
                then("둘 다 scheduledTaskScheduler가 아니다") {
                    val scheduler = context.getBean(SCHEDULED_SCHEDULER_BEAN)

                    (channelExecutor(INBOUND_CHANNEL_BEAN) === scheduler) shouldBe false
                    (channelExecutor(OUTBOUND_CHANNEL_BEAN) === scheduler) shouldBe false
                }
            }

            `when`("채팅 전용 실행기 빈과 비교하면") {
                then("수신 채널은 수신 전용, 송신 채널은 송신 전용 빈을 쓴다") {
                    (channelExecutor(INBOUND_CHANNEL_BEAN) === chatExecutor(INBOUND_EXECUTOR_BEAN)) shouldBe true
                    (channelExecutor(OUTBOUND_CHANNEL_BEAN) === chatExecutor(OUTBOUND_EXECUTOR_BEAN)) shouldBe true
                }
            }

            `when`("크기와 스레드 이름을 보면") {
                then("수신은 고정 8개 chat-inbound-, 송신은 고정 4개 chat-outbound-") {
                    val inbound = chatExecutor(INBOUND_EXECUTOR_BEAN)
                    val outbound = chatExecutor(OUTBOUND_EXECUTOR_BEAN)

                    inbound.corePoolSize shouldBe EXPECTED_INBOUND_THREADS
                    inbound.maxPoolSize shouldBe EXPECTED_INBOUND_THREADS
                    inbound.threadNamePrefix shouldBe EXPECTED_INBOUND_PREFIX
                    outbound.corePoolSize shouldBe EXPECTED_OUTBOUND_THREADS
                    outbound.maxPoolSize shouldBe EXPECTED_OUTBOUND_THREADS
                    outbound.threadNamePrefix shouldBe EXPECTED_OUTBOUND_PREFIX
                }
            }
        }
    }

    private companion object {
        const val SCHEDULED_SCHEDULER_BEAN = "scheduledTaskScheduler"
        const val INBOUND_CHANNEL_BEAN = "clientInboundChannel"
        const val OUTBOUND_CHANNEL_BEAN = "clientOutboundChannel"
        const val INBOUND_EXECUTOR_BEAN = "chatInboundChannelExecutor"
        const val OUTBOUND_EXECUTOR_BEAN = "chatOutboundChannelExecutor"
        const val EXPECTED_INBOUND_THREADS = 8
        const val EXPECTED_OUTBOUND_THREADS = 4
        const val EXPECTED_INBOUND_PREFIX = "chat-inbound-"
        const val EXPECTED_OUTBOUND_PREFIX = "chat-outbound-"
    }
}
