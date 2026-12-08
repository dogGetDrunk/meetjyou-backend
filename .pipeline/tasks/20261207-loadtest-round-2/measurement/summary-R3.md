# Load test repetition R3

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R3-1 | 1 | 3.72 | 12.23 | PASS | all judged APIs within limits | - | 481/0 |
| R3-2 | 2 | 7.27 | 23.81 | PASS | all judged APIs within limits | - | 447/0 |
| R3-2.5 | 2.5 | 9.19 | 30.62 | PASS | all judged APIs within limits | - | 557/0 |
| R3-3 | 3 | 10.65 | 36.06 | PASS | all judged APIs within limits | - | 486/0 |
| R3-3.5 | 3.5 | 7.70 | 35.73 | FAIL | limit exceeded | STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /notification-center/notices, POST /notification-center/sent-applications/read, GET /posts, GET /posts/{uuid}, GET /chat/rooms/{uuid}/messages, POST /notification-center/received-applications/read, POST /notification-center/notices/read, GET /posts/author/{uuid}, GET /users/{uuid}/basic-info, GET /users/me/parties, GET /notification-center/sent-applications, GET /notification-center/received-applications, WS open /ws-chat, POST /posts/img/thumbnail/par/download | 504/0 |

## Stage R3-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 452 | 215 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 308 | 187 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 67 | 138 | 0.00 | 0 | PASS |
| GET /users/me/parties | 423 | 121 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 301 | 117 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 66 | 125 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 103 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 68 | 129 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 68 | 107 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 68 | 109 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 68 | 120 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 16 | 111 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 52 | 128 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 30 | 193 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 5 | 138 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 5 | 72 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 29 | 129 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 29 | 133 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 29 | 125 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 29 | 163 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 54 | 167 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 52 | 52 | 7.8 |
| app-open | 180 | 180 | 26.9 |
| apply | 30 | 30 | 4.5 |
| chat | 29 | 29 | 4.3 |
| create-party-post | 5 | 5 | 0.7 |
| host-alerts-approve | 16 | 16 | 2.4 |
| lounge-scroll | 87 | 87 | 13.0 |
| my-page | 8 | 8 | 1.2 |
| post-detail | 198 | 198 | 29.6 |
| profile | 65 | 65 | 9.7 |

## Stage R3-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 902 | 225 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 610 | 182 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 122 | 117 | 0.00 | 0 | PASS |
| GET /users/me/parties | 856 | 71 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 565 | 94 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 59 | 102 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 24 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 138 | 103 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 138 | 101 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 138 | 96 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 138 | 91 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 38 | 104 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 100 | 72 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 65 | 205 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 8 | 109 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 8 | 127 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 64 | 70 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 64 | 69 | 0.00 | 0 | PASS |
| WS open /ws-chat | 64 | 43 | 0.00 | 0 | PASS |
| STOMP CONNECT | 64 | 130 | 0.00 | 0 | PASS |
| STOMP SEND echo | 120 | 153 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 100 | 100 | 7.6 |
| app-open | 360 | 360 | 27.5 |
| apply | 65 | 65 | 5.0 |
| chat | 64 | 64 | 4.9 |
| create-party-post | 8 | 8 | 0.6 |
| host-alerts-approve | 38 | 38 | 2.9 |
| lounge-scroll | 174 | 174 | 13.3 |
| my-page | 17 | 17 | 1.3 |
| post-detail | 371 | 371 | 28.3 |
| profile | 112 | 112 | 8.6 |

## Stage R3-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1145 | 307 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 753 | 267 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 151 | 179 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1111 | 101 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 687 | 103 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 119 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 40 | 49 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 178 | 118 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 178 | 105 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 178 | 115 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 178 | 110 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 51 | 89 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 127 | 118 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 60 | 271 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 295 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 23 | 186 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 23 | 208 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 94 | 126 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 94 | 139 | 0.00 | 0 | PASS |
| WS open /ws-chat | 94 | 43 | 0.00 | 0 | PASS |
| STOMP CONNECT | 94 | 174 | 0.00 | 0 | PASS |
| STOMP SEND echo | 178 | 262 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 127 | 127 | 7.7 |
| app-open | 450 | 450 | 27.2 |
| apply | 60 | 60 | 3.6 |
| chat | 94 | 94 | 5.7 |
| create-party-post | 23 | 23 | 1.4 |
| host-alerts-approve | 51 | 51 | 3.1 |
| lounge-scroll | 222 | 222 | 13.4 |
| my-page | 19 | 19 | 1.1 |
| post-detail | 467 | 467 | 28.2 |
| profile | 141 | 141 | 8.5 |

## Stage R3-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1358 | 528 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 873 | 440 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 157 | 301 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1334 | 191 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 764 | 194 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 62 | 94 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 27 | 57 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 220 | 188 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 220 | 195 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 220 | 194 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 220 | 202 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 73 | 161 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 147 | 192 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 83 | 511 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 434 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 24 | 238 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 24 | 388 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 115 | 215 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 115 | 209 | 0.00 | 0 | PASS |
| WS open /ws-chat | 115 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 115 | 268 | 0.00 | 0 | PASS |
| STOMP SEND echo | 222 | 474 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 147 | 147 | 7.7 |
| app-open | 540 | 540 | 28.2 |
| apply | 83 | 83 | 4.3 |
| chat | 115 | 115 | 6.0 |
| create-party-post | 24 | 24 | 1.3 |
| host-alerts-approve | 73 | 73 | 3.8 |
| lounge-scroll | 254 | 254 | 13.2 |
| my-page | 23 | 23 | 1.2 |
| post-detail | 514 | 514 | 26.8 |
| profile | 144 | 144 | 7.5 |

## Stage R3-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2217 | 11902 | 8.21 | 0 | FAIL |
| GET /posts/{uuid} | 742 | 11804 | 10.24 | 0 | FAIL |
| GET /posts/author/{uuid} | 127 | 10512 | 7.09 | 0 | FAIL |
| GET /users/me/parties | 1459 | 10391 | 7.27 | 0 | FAIL |
| GET /users/{uuid}/basic-info | 655 | 10479 | 5.19 | 0 | FAIL |
| POST /posts/img/thumbnail/par/download | 62 | 4887 | 0.00 | 0 | FAIL |
| POST /posts/{uuid}/img/original/par/download | 31 | 4812 | 3.23 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 149 | 11228 | 12.75 | 0 | FAIL |
| GET /notification-center/received-applications | 149 | 9891 | 6.04 | 0 | FAIL |
| GET /notification-center/sent-applications | 149 | 9894 | 8.05 | 0 | FAIL |
| POST /notification-center/notices/read | 149 | 10516 | 5.37 | 0 | FAIL |
| POST /notification-center/received-applications/read | 57 | 9769 | 10.53 | 0 | FAIL |
| POST /notification-center/sent-applications/read | 92 | 10438 | 11.96 | 0 | FAIL |
| POST /parties/{uuid}/join-requests | 81 | 15034 | 8.64 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 9691 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 14 | 10910 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 14 | 11603 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 89 | 11601 | 5.62 | 0 | FAIL |
| POST /chat/rooms/{uuid}/read | 7 | 6089 | 14.29 | 0 | INSUFFICIENT |
| WS open /ws-chat | 89 | 5992 | 0.00 | 0 | FAIL |
| STOMP CONNECT | 89 | 4873 | 92.13 | 0 | FAIL |
| STOMP SEND echo | 7 | 3857 | 85.71 | 0 | INSUFFICIENT |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 92 | 50 | 5.0 |
| app-open | 630 | 458 | 34.2 |
| apply | 89 | 71 | 4.8 |
| chat | 96 | 0 | 5.2 |
| create-party-post | 14 | 10 | 0.8 |
| host-alerts-approve | 57 | 36 | 3.1 |
| lounge-scroll | 245 | 224 | 13.3 |
| my-page | 16 | 15 | 0.9 |
| post-detail | 486 | 416 | 26.4 |
| profile | 118 | 106 | 6.4 |

