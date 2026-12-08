# Load test repetition fix-d30-run4

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| fix-d30-run4-6 | 6 | 21.73 | 70.20 | PASS | all judged APIs within limits | - | 0/0 |
| fix-d30-run4-8 | 8 | 29.12 | 96.12 | FAIL | limit exceeded | POST /parties/{uuid}/join-requests | 0/0 |

## Stage fix-d30-run4-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2708 | 397 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1842 | 594 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 367 | 334 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2597 | 225 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1673 | 228 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 405 | 235 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 405 | 219 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 405 | 251 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 405 | 186 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 110 | 428 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 295 | 186 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 172 | 707 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 6 | 1540 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 25 | 298 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 25 | 347 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 206 | 399 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 206 | 314 | 0.00 | 0 | PASS |
| WS open /ws-chat | 206 | 5 | 0.00 | 0 | PASS |
| STOMP CONNECT | 206 | 417 | 0.00 | 0 | PASS |
| STOMP SEND echo | 372 | 364 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 295 | 295 | 7.5 |
| app-open | 1080 | 1080 | 27.6 |
| apply | 172 | 172 | 4.4 |
| chat | 206 | 206 | 5.3 |
| create-party-post | 25 | 25 | 0.6 |
| host-alerts-approve | 110 | 110 | 2.8 |
| lounge-scroll | 523 | 523 | 13.4 |
| my-page | 63 | 63 | 1.6 |
| post-detail | 1107 | 1107 | 28.3 |
| profile | 331 | 331 | 8.5 |

## Stage fix-d30-run4-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3620 | 564 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2459 | 869 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 478 | 481 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3576 | 317 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2185 | 323 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 548 | 356 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 548 | 302 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 548 | 345 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 548 | 286 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 145 | 498 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 403 | 253 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 204 | 1048 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 12 | 2586 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 40 | 408 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 40 | 473 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 328 | 568 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 328 | 450 | 0.00 | 0 | PASS |
| WS open /ws-chat | 328 | 13 | 0.00 | 0 | PASS |
| STOMP CONNECT | 328 | 565 | 0.00 | 0 | PASS |
| STOMP SEND echo | 635 | 529 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 403 | 403 | 7.7 |
| app-open | 1440 | 1440 | 27.5 |
| apply | 204 | 204 | 3.9 |
| chat | 328 | 328 | 6.3 |
| create-party-post | 40 | 40 | 0.8 |
| host-alerts-approve | 145 | 145 | 2.8 |
| lounge-scroll | 700 | 700 | 13.4 |
| my-page | 78 | 78 | 1.5 |
| post-detail | 1465 | 1465 | 28.0 |
| profile | 438 | 438 | 8.4 |

