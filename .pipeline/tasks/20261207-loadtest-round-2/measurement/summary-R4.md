# Load test repetition R4

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R4-1 | 1 | 3.52 | 12.32 | PASS | all judged APIs within limits | - | 485/0 |
| R4-2 | 2 | 7.19 | 23.87 | PASS | all judged APIs within limits | - | 496/0 |
| R4-2.5 | 2.5 | 9.21 | 30.38 | PASS | all judged APIs within limits | - | 554/0 |
| R4-3 | 3 | 10.97 | 35.97 | PASS | all judged APIs within limits | - | 512/0 |
| R4-3.5 | 3.5 | 12.80 | 42.57 | FAIL | limit exceeded | STOMP SEND echo, STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts, GET /posts/{uuid} | 523/0 |

## Stage R4-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 440 | 157 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 299 | 127 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 46 | 92 | 0.00 | 0 | INSUFFICIENT |
| GET /users/me/parties | 443 | 58 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 261 | 58 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 61 | 71 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 36 | 54 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 72 | 62 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 72 | 53 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 72 | 61 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 72 | 53 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 17 | 55 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 55 | 71 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 36 | 144 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 3 | 62 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 3 | 70 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 40 | 52 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 40 | 51 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 40 | 46 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 40 | 101 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 69 | 93 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 55 | 55 | 8.7 |
| app-open | 180 | 180 | 28.4 |
| apply | 36 | 36 | 5.7 |
| chat | 40 | 40 | 6.3 |
| create-party-post | 3 | 3 | 0.5 |
| host-alerts-approve | 17 | 17 | 2.7 |
| lounge-scroll | 77 | 77 | 12.2 |
| my-page | 12 | 12 | 1.9 |
| post-detail | 173 | 173 | 27.3 |
| profile | 40 | 40 | 6.3 |

## Stage R4-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 902 | 205 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 588 | 159 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 119 | 106 | 0.00 | 0 | PASS |
| GET /users/me/parties | 883 | 62 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 551 | 80 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 64 | 46 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 33 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 124 | 70 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 124 | 74 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 124 | 101 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 124 | 80 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 30 | 67 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 94 | 72 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 65 | 168 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 7 | 175 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 7 | 97 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 78 | 93 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 78 | 75 | 0.00 | 0 | PASS |
| WS open /ws-chat | 78 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 78 | 125 | 0.00 | 0 | PASS |
| STOMP SEND echo | 146 | 152 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 94 | 94 | 7.3 |
| app-open | 360 | 360 | 27.8 |
| apply | 65 | 65 | 5.0 |
| chat | 78 | 78 | 6.0 |
| create-party-post | 7 | 7 | 0.5 |
| host-alerts-approve | 30 | 30 | 2.3 |
| lounge-scroll | 175 | 175 | 13.5 |
| my-page | 17 | 17 | 1.3 |
| post-detail | 359 | 359 | 27.7 |
| profile | 110 | 110 | 8.5 |

## Stage R4-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1145 | 529 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 765 | 385 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 159 | 314 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1093 | 183 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 699 | 185 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 74 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 38 | 49 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 175 | 182 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 175 | 185 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 175 | 181 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 175 | 161 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 43 | 64 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 132 | 161 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 69 | 699 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 17 | 110 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 17 | 207 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 88 | 184 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 88 | 281 | 0.00 | 0 | PASS |
| WS open /ws-chat | 88 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 88 | 321 | 0.00 | 0 | PASS |
| STOMP SEND echo | 165 | 311 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 132 | 132 | 8.0 |
| app-open | 450 | 450 | 27.2 |
| apply | 69 | 69 | 4.2 |
| chat | 88 | 88 | 5.3 |
| create-party-post | 17 | 17 | 1.0 |
| host-alerts-approve | 43 | 43 | 2.6 |
| lounge-scroll | 228 | 228 | 13.8 |
| my-page | 28 | 28 | 1.7 |
| post-detail | 457 | 457 | 27.6 |
| profile | 145 | 145 | 8.8 |

## Stage R4-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1380 | 510 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 916 | 424 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 167 | 397 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1315 | 188 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 820 | 194 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 63 | 117 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 37 | 49 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 206 | 175 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 206 | 189 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 206 | 197 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 206 | 193 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 57 | 153 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 149 | 192 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 78 | 530 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 571 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 17 | 224 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 17 | 499 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 109 | 254 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 109 | 200 | 0.00 | 0 | PASS |
| WS open /ws-chat | 109 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 109 | 335 | 0.00 | 0 | PASS |
| STOMP SEND echo | 195 | 412 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 149 | 149 | 7.5 |
| app-open | 540 | 540 | 27.3 |
| apply | 78 | 78 | 3.9 |
| chat | 109 | 109 | 5.5 |
| create-party-post | 17 | 17 | 0.9 |
| host-alerts-approve | 57 | 57 | 2.9 |
| lounge-scroll | 283 | 283 | 14.3 |
| my-page | 30 | 30 | 1.5 |
| post-detail | 557 | 557 | 28.2 |
| profile | 155 | 155 | 7.8 |

## Stage R4-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1581 | 1218 | 0.00 | 0 | FAIL |
| GET /posts/{uuid} | 1051 | 1198 | 0.00 | 0 | FAIL |
| GET /posts/author/{uuid} | 231 | 605 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1569 | 478 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 985 | 420 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 75 | 210 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 25 | 114 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 235 | 487 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 235 | 406 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 235 | 505 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 235 | 595 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 64 | 345 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 171 | 603 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 86 | 1406 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 1394 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 17 | 851 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 17 | 1209 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 146 | 688 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 142 | 488 | 0.00 | 0 | PASS |
| WS open /ws-chat | 146 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 146 | 3548 | 2.74 | 0 | FAIL |
| STOMP SEND echo | 268 | 4185 | 3.36 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 171 | 171 | 7.4 |
| app-open | 630 | 630 | 27.2 |
| apply | 86 | 86 | 3.7 |
| chat | 146 | 133 | 6.3 |
| create-party-post | 17 | 17 | 0.7 |
| host-alerts-approve | 64 | 64 | 2.8 |
| lounge-scroll | 304 | 304 | 13.1 |
| my-page | 27 | 27 | 1.2 |
| post-detail | 653 | 653 | 28.2 |
| profile | 219 | 219 | 9.5 |

