# Load test repetition pool2-d30

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| pool2-d30-6 | 6 | 21.36 | 70.12 | FAIL | limit exceeded | STOMP SEND echo, STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts/{uuid} | 0/0 |
| pool2-d30-8 | 8 | 27.84 | 93.44 | FAIL | limit exceeded | STOMP SEND echo, STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts/{uuid} | 0/0 |

## Stage pool2-d30-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2729 | 674 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1862 | 1077 | 0.00 | 0 | FAIL |
| GET /posts/author/{uuid} | 366 | 593 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2618 | 379 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1685 | 388 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 415 | 423 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 415 | 363 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 415 | 419 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 415 | 401 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 108 | 713 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 307 | 335 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 168 | 1322 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 4 | 2063 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 24 | 549 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 24 | 652 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 217 | 719 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 163 | 514 | 0.00 | 0 | PASS |
| WS open /ws-chat | 217 | 13 | 0.00 | 0 | PASS |
| STOMP CONNECT | 217 | 4587 | 24.88 | 0 | FAIL |
| STOMP SEND echo | 253 | 4632 | 26.88 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 307 | 307 | 7.7 |
| app-open | 1080 | 1080 | 27.2 |
| apply | 168 | 168 | 4.2 |
| chat | 217 | 95 | 5.5 |
| create-party-post | 24 | 24 | 0.6 |
| host-alerts-approve | 108 | 108 | 2.7 |
| lounge-scroll | 545 | 545 | 13.7 |
| my-page | 71 | 71 | 1.8 |
| post-detail | 1110 | 1110 | 28.0 |
| profile | 336 | 336 | 8.5 |

## Stage pool2-d30-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3632 | 672 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2458 | 1057 | 0.00 | 0 | FAIL |
| GET /posts/author/{uuid} | 466 | 597 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3540 | 386 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2166 | 383 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 551 | 426 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 551 | 371 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 551 | 406 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 551 | 400 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 152 | 554 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 399 | 327 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 219 | 1311 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 9 | 2103 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 56 | 639 | 0.00 | 0 | PASS |
| POST /posts | 56 | 737 | 0.00 | 0 | PASS |
| GET /chat/rooms/{uuid}/messages | 302 | 705 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 214 | 514 | 0.00 | 0 | PASS |
| WS open /ws-chat | 302 | 8 | 0.00 | 0 | PASS |
| STOMP CONNECT | 302 | 4785 | 29.14 | 0 | FAIL |
| STOMP SEND echo | 343 | 4848 | 32.65 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 399 | 399 | 7.7 |
| app-open | 1440 | 1440 | 27.6 |
| apply | 219 | 219 | 4.2 |
| chat | 302 | 102 | 5.8 |
| create-party-post | 56 | 56 | 1.1 |
| host-alerts-approve | 152 | 152 | 2.9 |
| lounge-scroll | 696 | 696 | 13.4 |
| my-page | 78 | 78 | 1.5 |
| post-detail | 1445 | 1445 | 27.7 |
| profile | 424 | 424 | 8.1 |

