# Load test repetition fix-d30-run6

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| fix-d30-run6-6 | 6 | 22.03 | 71.53 | PASS | all judged APIs within limits | - | 0/0 |
| fix-d30-run6-8 | 8 | 29.27 | 94.77 | FAIL | limit exceeded | POST /parties/{uuid}/join-requests | 0/0 |

## Stage fix-d30-run6-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2708 | 408 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1911 | 612 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 375 | 347 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2596 | 225 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1704 | 232 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 432 | 256 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 432 | 220 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 432 | 252 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 432 | 189 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 111 | 327 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 321 | 187 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 163 | 716 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 6 | 1348 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 32 | 312 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 32 | 392 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 202 | 410 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 202 | 319 | 0.00 | 0 | PASS |
| WS open /ws-chat | 202 | 5 | 0.00 | 0 | PASS |
| STOMP CONNECT | 202 | 409 | 0.00 | 0 | PASS |
| STOMP SEND echo | 381 | 365 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 321 | 321 | 8.1 |
| app-open | 1080 | 1080 | 27.2 |
| apply | 163 | 163 | 4.1 |
| chat | 202 | 202 | 5.1 |
| create-party-post | 32 | 32 | 0.8 |
| host-alerts-approve | 111 | 111 | 2.8 |
| lounge-scroll | 516 | 516 | 13.0 |
| my-page | 59 | 59 | 1.5 |
| post-detail | 1138 | 1138 | 28.7 |
| profile | 344 | 344 | 8.7 |

## Stage fix-d30-run6-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3648 | 579 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2490 | 875 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 488 | 483 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3469 | 320 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2224 | 328 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 562 | 342 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 562 | 299 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 562 | 368 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 562 | 308 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 154 | 581 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 408 | 270 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 227 | 1080 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 10 | 1689 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 41 | 429 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 41 | 487 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 274 | 587 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 274 | 415 | 0.00 | 0 | PASS |
| WS open /ws-chat | 274 | 14 | 0.00 | 0 | PASS |
| STOMP CONNECT | 274 | 538 | 0.00 | 0 | PASS |
| STOMP SEND echo | 514 | 524 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 408 | 408 | 7.7 |
| app-open | 1440 | 1440 | 27.3 |
| apply | 227 | 227 | 4.3 |
| chat | 274 | 274 | 5.2 |
| create-party-post | 41 | 41 | 0.8 |
| host-alerts-approve | 154 | 154 | 2.9 |
| lounge-scroll | 727 | 727 | 13.8 |
| my-page | 81 | 81 | 1.5 |
| post-detail | 1471 | 1471 | 27.9 |
| profile | 445 | 445 | 8.4 |

