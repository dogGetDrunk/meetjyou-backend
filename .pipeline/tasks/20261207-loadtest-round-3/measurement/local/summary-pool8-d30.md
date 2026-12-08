# Load test repetition pool8-d30

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| pool8-d30-6 | 6 | 21.69 | 71.13 | PASS | all judged APIs within limits | - | 0/0 |
| pool8-d30-8 | 8 | 29.20 | 94.66 | PASS | all judged APIs within limits | - | 0/0 |

## Stage pool8-d30-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2690 | 401 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1840 | 600 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 349 | 340 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2642 | 229 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1658 | 230 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 412 | 250 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 412 | 221 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 412 | 250 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 412 | 189 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 109 | 410 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 303 | 189 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 166 | 687 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 1052 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 34 | 296 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 34 | 334 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 224 | 410 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 224 | 323 | 0.00 | 0 | PASS |
| WS open /ws-chat | 224 | 7 | 0.00 | 0 | PASS |
| STOMP CONNECT | 224 | 410 | 0.00 | 0 | PASS |
| STOMP SEND echo | 431 | 360 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 303 | 303 | 7.8 |
| app-open | 1080 | 1080 | 27.7 |
| apply | 166 | 166 | 4.3 |
| chat | 224 | 224 | 5.7 |
| create-party-post | 34 | 34 | 0.9 |
| host-alerts-approve | 109 | 109 | 2.8 |
| lounge-scroll | 496 | 496 | 12.7 |
| my-page | 57 | 57 | 1.5 |
| post-detail | 1109 | 1109 | 28.4 |
| profile | 326 | 326 | 8.4 |

## Stage pool8-d30-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3635 | 407 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2461 | 599 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 487 | 347 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3514 | 224 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2234 | 227 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 533 | 248 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 533 | 219 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 533 | 250 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 533 | 189 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 140 | 378 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 393 | 191 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 205 | 763 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 9 | 1175 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 46 | 305 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 46 | 358 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 294 | 410 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 294 | 317 | 0.00 | 0 | PASS |
| WS open /ws-chat | 294 | 4 | 0.00 | 0 | PASS |
| STOMP CONNECT | 294 | 417 | 0.00 | 0 | PASS |
| STOMP SEND echo | 561 | 361 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 393 | 393 | 7.5 |
| app-open | 1440 | 1440 | 27.4 |
| apply | 205 | 205 | 3.9 |
| chat | 294 | 294 | 5.6 |
| create-party-post | 46 | 46 | 0.9 |
| host-alerts-approve | 140 | 140 | 2.7 |
| lounge-scroll | 709 | 709 | 13.5 |
| my-page | 88 | 88 | 1.7 |
| post-detail | 1496 | 1496 | 28.5 |
| profile | 445 | 445 | 8.5 |

