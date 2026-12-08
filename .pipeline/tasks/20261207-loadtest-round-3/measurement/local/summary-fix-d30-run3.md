# Load test repetition fix-d30-run3

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| fix-d30-run3-6 | 6 | 21.44 | 70.91 | PASS | all judged APIs within limits | - | 0/0 |
| fix-d30-run3-8 | 8 | 29.81 | 95.88 | PASS | all judged APIs within limits | - | 0/0 |

## Stage fix-d30-run3-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2678 | 407 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1834 | 604 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 340 | 351 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2647 | 230 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1620 | 232 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 410 | 241 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 410 | 218 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 410 | 254 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 410 | 192 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 109 | 324 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 301 | 190 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 178 | 710 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 4 | 1364 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 25 | 292 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 25 | 349 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 231 | 401 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 231 | 324 | 0.00 | 0 | PASS |
| WS open /ws-chat | 231 | 7 | 0.00 | 0 | PASS |
| STOMP CONNECT | 231 | 431 | 0.00 | 0 | PASS |
| STOMP SEND echo | 439 | 368 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 301 | 301 | 7.8 |
| app-open | 1080 | 1080 | 28.0 |
| apply | 178 | 178 | 4.6 |
| chat | 231 | 231 | 6.0 |
| create-party-post | 25 | 25 | 0.6 |
| host-alerts-approve | 109 | 109 | 2.8 |
| lounge-scroll | 493 | 493 | 12.8 |
| my-page | 56 | 56 | 1.5 |
| post-detail | 1077 | 1077 | 27.9 |
| profile | 309 | 309 | 8.0 |

## Stage fix-d30-run3-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3650 | 401 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2550 | 598 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 515 | 338 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3506 | 229 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2313 | 231 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 549 | 237 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 549 | 206 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 549 | 240 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 549 | 176 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 122 | 401 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 427 | 191 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 205 | 691 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 4 | 1015 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 36 | 297 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 36 | 359 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 294 | 402 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 294 | 323 | 0.00 | 0 | PASS |
| WS open /ws-chat | 294 | 6 | 0.00 | 0 | PASS |
| STOMP CONNECT | 294 | 419 | 0.00 | 0 | PASS |
| STOMP SEND echo | 522 | 367 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 427 | 427 | 8.0 |
| app-open | 1441 | 1441 | 26.9 |
| apply | 205 | 205 | 3.8 |
| chat | 294 | 294 | 5.5 |
| create-party-post | 36 | 36 | 0.7 |
| host-alerts-approve | 122 | 122 | 2.3 |
| lounge-scroll | 732 | 732 | 13.6 |
| my-page | 89 | 89 | 1.7 |
| post-detail | 1545 | 1545 | 28.8 |
| profile | 474 | 474 | 8.8 |

