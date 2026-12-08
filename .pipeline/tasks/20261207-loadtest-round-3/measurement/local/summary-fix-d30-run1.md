# Load test repetition fix-d30-run1

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| fix-d30-run1-6 | 6 | 22.32 | 71.06 | PASS | all judged APIs within limits | - | 0/0 |
| fix-d30-run1-8 | 8 | 29.30 | 94.61 | FAIL | limit exceeded | POST /parties/{uuid}/join-requests, GET /posts/{uuid} | 0/0 |

## Stage fix-d30-run1-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2757 | 407 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1860 | 604 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 364 | 343 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2589 | 229 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1717 | 231 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 420 | 241 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 420 | 220 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 420 | 249 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 420 | 183 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 110 | 173 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 310 | 206 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 167 | 697 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 1061 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 21 | 298 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 21 | 353 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 204 | 376 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 204 | 286 | 0.00 | 0 | PASS |
| WS open /ws-chat | 204 | 8 | 0.00 | 0 | PASS |
| STOMP CONNECT | 204 | 432 | 0.00 | 0 | PASS |
| STOMP SEND echo | 377 | 368 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 310 | 310 | 7.7 |
| app-open | 1080 | 1080 | 26.9 |
| apply | 167 | 167 | 4.2 |
| chat | 204 | 204 | 5.1 |
| create-party-post | 21 | 21 | 0.5 |
| host-alerts-approve | 110 | 110 | 2.7 |
| lounge-scroll | 576 | 576 | 14.3 |
| my-page | 61 | 61 | 1.5 |
| post-detail | 1155 | 1155 | 28.7 |
| profile | 334 | 334 | 8.3 |

## Stage fix-d30-run1-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3628 | 758 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2484 | 1107 | 0.00 | 0 | FAIL |
| GET /posts/author/{uuid} | 504 | 615 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3498 | 464 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2267 | 481 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 526 | 505 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 526 | 466 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 526 | 489 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 526 | 434 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 147 | 474 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 379 | 477 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 214 | 1383 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 7 | 1816 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 32 | 697 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 32 | 741 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 293 | 700 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 293 | 533 | 0.00 | 0 | PASS |
| WS open /ws-chat | 293 | 18 | 0.00 | 0 | PASS |
| STOMP CONNECT | 293 | 869 | 0.00 | 0 | PASS |
| STOMP SEND echo | 561 | 785 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 379 | 379 | 7.2 |
| app-open | 1440 | 1440 | 27.3 |
| apply | 214 | 214 | 4.1 |
| chat | 293 | 293 | 5.6 |
| create-party-post | 32 | 32 | 0.6 |
| host-alerts-approve | 147 | 147 | 2.8 |
| lounge-scroll | 716 | 716 | 13.6 |
| my-page | 82 | 82 | 1.6 |
| post-detail | 1506 | 1506 | 28.6 |
| profile | 465 | 465 | 8.8 |

