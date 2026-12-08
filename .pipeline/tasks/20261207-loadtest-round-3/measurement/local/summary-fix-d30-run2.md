# Load test repetition fix-d30-run2

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| fix-d30-run2-6 | 6 | 21.96 | 69.92 | FAIL | limit exceeded | POST /parties/{uuid}/join-requests, GET /posts/{uuid} | 0/0 |
| fix-d30-run2-8 | 8 | 28.99 | 93.94 | PASS | all judged APIs within limits | - | 0/0 |

## Stage fix-d30-run2-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2691 | 783 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1857 | 1227 | 0.00 | 0 | FAIL |
| GET /posts/author/{uuid} | 395 | 709 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2561 | 444 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1740 | 460 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 388 | 488 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 388 | 412 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 388 | 490 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 388 | 468 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 105 | 582 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 283 | 454 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 169 | 1588 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 7 | 2339 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 27 | 702 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 27 | 724 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 200 | 791 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 200 | 588 | 0.00 | 0 | PASS |
| WS open /ws-chat | 200 | 18 | 0.00 | 0 | PASS |
| STOMP CONNECT | 200 | 886 | 0.00 | 0 | PASS |
| STOMP SEND echo | 371 | 805 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 283 | 283 | 7.2 |
| app-open | 1067 | 1067 | 27.0 |
| apply | 169 | 169 | 4.3 |
| chat | 200 | 200 | 5.1 |
| create-party-post | 27 | 27 | 0.7 |
| host-alerts-approve | 105 | 105 | 2.7 |
| lounge-scroll | 530 | 530 | 13.4 |
| my-page | 63 | 63 | 1.6 |
| post-detail | 1143 | 1143 | 28.9 |
| profile | 365 | 365 | 9.2 |

## Stage fix-d30-run2-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3649 | 445 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2443 | 660 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 483 | 386 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3486 | 246 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2200 | 255 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 530 | 268 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 530 | 243 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 530 | 274 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 530 | 211 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 155 | 382 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 375 | 211 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 234 | 807 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 12 | 1602 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 48 | 330 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 48 | 403 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 279 | 452 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 279 | 349 | 0.00 | 0 | PASS |
| WS open /ws-chat | 279 | 10 | 0.00 | 0 | PASS |
| STOMP CONNECT | 279 | 467 | 0.00 | 0 | PASS |
| STOMP SEND echo | 540 | 400 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 375 | 375 | 7.2 |
| app-open | 1440 | 1440 | 27.6 |
| apply | 234 | 234 | 4.5 |
| chat | 279 | 279 | 5.3 |
| create-party-post | 48 | 48 | 0.9 |
| host-alerts-approve | 155 | 155 | 3.0 |
| lounge-scroll | 721 | 721 | 13.8 |
| my-page | 88 | 88 | 1.7 |
| post-detail | 1432 | 1432 | 27.4 |
| profile | 446 | 446 | 8.5 |

