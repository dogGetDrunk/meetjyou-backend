# Load test repetition apc8

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| apc8-6 | 6 | 22.61 | 73.11 | PASS | all judged APIs within limits | - | 0/0 |
| apc8-8 | 8 | 29.32 | 94.95 | PASS | all judged APIs within limits | - | 0/0 |

## Stage apc8-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2721 | 119 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1993 | 184 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 389 | 106 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2615 | 65 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1778 | 64 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 438 | 87 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 438 | 76 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 438 | 77 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 438 | 70 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 106 | 47 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 332 | 49 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 154 | 201 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 450 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 29 | 98 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 29 | 128 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 213 | 112 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 213 | 80 | 0.00 | 0 | PASS |
| WS open /ws-chat | 213 | 9 | 0.00 | 0 | PASS |
| STOMP CONNECT | 213 | 145 | 0.00 | 0 | PASS |
| STOMP SEND echo | 406 | 149 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 332 | 332 | 8.2 |
| app-open | 1080 | 1080 | 26.5 |
| apply | 154 | 154 | 3.8 |
| chat | 213 | 213 | 5.2 |
| create-party-post | 29 | 29 | 0.7 |
| host-alerts-approve | 106 | 106 | 2.6 |
| lounge-scroll | 532 | 532 | 13.1 |
| my-page | 64 | 64 | 1.6 |
| post-detail | 1208 | 1208 | 29.7 |
| profile | 352 | 352 | 8.6 |

## Stage apc8-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3664 | 87 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2536 | 126 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 477 | 75 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3445 | 48 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2213 | 49 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /posts/{uuid}/img/original/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 580 | 52 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 580 | 46 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 580 | 52 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 580 | 39 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 152 | 67 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 428 | 42 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 227 | 144 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 9 | 236 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 43 | 62 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 43 | 79 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 261 | 82 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 261 | 65 | 0.00 | 0 | PASS |
| WS open /ws-chat | 261 | 4 | 0.00 | 0 | PASS |
| STOMP CONNECT | 261 | 90 | 0.00 | 0 | PASS |
| STOMP SEND echo | 490 | 140 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 428 | 428 | 8.1 |
| app-open | 1440 | 1440 | 27.3 |
| apply | 227 | 227 | 4.3 |
| chat | 261 | 261 | 4.9 |
| create-party-post | 43 | 43 | 0.8 |
| host-alerts-approve | 152 | 152 | 2.9 |
| lounge-scroll | 741 | 741 | 14.0 |
| my-page | 65 | 65 | 1.2 |
| post-detail | 1478 | 1478 | 28.0 |
| profile | 443 | 443 | 8.4 |

