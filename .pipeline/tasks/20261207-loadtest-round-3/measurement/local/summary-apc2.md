# Load test repetition apc2

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| apc2-6 | 6 | 21.93 | 71.51 | PASS | all judged APIs within limits | - | 0/0 |
| apc2-8 | 8 | 28.50 | 94.91 | PASS | all judged APIs within limits | - | 0/0 |

## Stage apc2-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2704 | 87 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1814 | 123 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 387 | 72 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2634 | 46 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1679 | 48 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 424 | 51 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 424 | 44 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 424 | 52 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 424 | 37 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 107 | 36 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 317 | 43 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 165 | 144 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 259 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 34 | 66 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 34 | 75 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 220 | 77 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 220 | 57 | 0.00 | 0 | PASS |
| WS open /ws-chat | 220 | 5 | 0.00 | 0 | PASS |
| STOMP CONNECT | 220 | 91 | 0.00 | 0 | PASS |
| STOMP SEND echo | 419 | 119 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 317 | 317 | 8.0 |
| app-open | 1080 | 1080 | 27.4 |
| apply | 165 | 165 | 4.2 |
| chat | 220 | 220 | 5.6 |
| create-party-post | 34 | 34 | 0.9 |
| host-alerts-approve | 107 | 107 | 2.7 |
| lounge-scroll | 510 | 510 | 12.9 |
| my-page | 64 | 64 | 1.6 |
| post-detail | 1096 | 1096 | 27.8 |
| profile | 354 | 354 | 9.0 |

## Stage apc2-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3595 | 82 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2479 | 121 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 429 | 70 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3537 | 46 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2115 | 46 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 553 | 49 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 553 | 43 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 553 | 49 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 553 | 37 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 143 | 37 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 410 | 41 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 243 | 138 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 6 | 225 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 43 | 60 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 43 | 73 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 307 | 79 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 307 | 59 | 0.00 | 0 | PASS |
| WS open /ws-chat | 307 | 4 | 0.00 | 0 | PASS |
| STOMP CONNECT | 307 | 115 | 0.00 | 0 | PASS |
| STOMP SEND echo | 600 | 158 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 410 | 410 | 8.0 |
| app-open | 1440 | 1440 | 28.1 |
| apply | 243 | 243 | 4.7 |
| chat | 307 | 307 | 6.0 |
| create-party-post | 43 | 43 | 0.8 |
| host-alerts-approve | 143 | 143 | 2.8 |
| lounge-scroll | 672 | 672 | 13.1 |
| my-page | 52 | 52 | 1.0 |
| post-detail | 1419 | 1419 | 27.7 |
| profile | 401 | 401 | 7.8 |

