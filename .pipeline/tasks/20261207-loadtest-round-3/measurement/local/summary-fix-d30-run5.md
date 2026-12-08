# Load test repetition fix-d30-run5

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| fix-d30-run5-6 | 6 | 21.64 | 70.47 | PASS | all judged APIs within limits | - | 0/0 |
| fix-d30-run5-8 | 8 | 29.07 | 94.95 | PASS | all judged APIs within limits | - | 0/0 |

## Stage fix-d30-run5-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2715 | 503 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1862 | 767 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 351 | 437 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2595 | 280 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1648 | 284 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 416 | 312 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 416 | 272 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 416 | 307 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 416 | 251 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 113 | 447 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 303 | 220 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 178 | 953 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 1449 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 41 | 387 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 41 | 437 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 197 | 488 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 197 | 398 | 0.00 | 0 | PASS |
| WS open /ws-chat | 197 | 19 | 0.00 | 0 | PASS |
| STOMP CONNECT | 197 | 463 | 0.00 | 0 | PASS |
| STOMP SEND echo | 383 | 485 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 303 | 303 | 7.8 |
| app-open | 1080 | 1080 | 27.7 |
| apply | 178 | 178 | 4.6 |
| chat | 197 | 197 | 5.1 |
| create-party-post | 41 | 41 | 1.1 |
| host-alerts-approve | 113 | 113 | 2.9 |
| lounge-scroll | 514 | 514 | 13.2 |
| my-page | 54 | 54 | 1.4 |
| post-detail | 1096 | 1096 | 28.1 |
| profile | 320 | 320 | 8.2 |

## Stage fix-d30-run5-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3626 | 463 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2490 | 701 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 471 | 397 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3497 | 257 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2198 | 265 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 565 | 291 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 565 | 246 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 565 | 303 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 565 | 215 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 169 | 425 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 396 | 207 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 211 | 816 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 9 | 1839 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 51 | 329 | 0.00 | 0 | PASS |
| POST /posts | 51 | 442 | 0.00 | 0 | PASS |
| GET /chat/rooms/{uuid}/messages | 283 | 455 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 283 | 355 | 0.00 | 0 | PASS |
| WS open /ws-chat | 283 | 9 | 0.00 | 0 | PASS |
| STOMP CONNECT | 283 | 457 | 0.00 | 0 | PASS |
| STOMP SEND echo | 530 | 424 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 396 | 396 | 7.6 |
| app-open | 1440 | 1440 | 27.5 |
| apply | 211 | 211 | 4.0 |
| chat | 283 | 283 | 5.4 |
| create-party-post | 51 | 51 | 1.0 |
| host-alerts-approve | 169 | 169 | 3.2 |
| lounge-scroll | 695 | 695 | 13.3 |
| my-page | 80 | 80 | 1.5 |
| post-detail | 1475 | 1475 | 28.2 |
| profile | 432 | 432 | 8.3 |

