# Load test repetition R5

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R5-1 | 1 | 3.67 | 12.97 | PASS | all judged APIs within limits | - | 493/0 |
| R5-2 | 2 | 7.26 | 23.96 | PASS | all judged APIs within limits | - | 456/0 |
| R5-2.5 | 2.5 | 9.08 | 29.89 | PASS | all judged APIs within limits | - | 584/0 |
| R5-3 | 3 | 10.86 | 36.42 | PASS | all judged APIs within limits | - | 479/0 |
| R5-3.5 | 3.5 | 10.04 | 37.98 | FAIL | limit exceeded | STOMP SEND echo, STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts, GET /posts/{uuid}, GET /notification-center/notices, POST /notification-center/sent-applications/read, GET /notification-center/sent-applications, POST /notification-center/notices/read, POST /notification-center/received-applications/read, GET /users/me/parties, GET /users/{uuid}/basic-info, GET /posts/author/{uuid}, GET /notification-center/received-applications, GET /chat/rooms/{uuid}/messages | 558/0 |

## Stage R5-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 442 | 217 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 299 | 169 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 70 | 111 | 0.00 | 0 | PASS |
| GET /users/me/parties | 443 | 86 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 276 | 89 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 55 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 37 | 92 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 83 | 68 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 83 | 58 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 83 | 66 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 83 | 65 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 20 | 47 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 63 | 86 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 35 | 157 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 5 | 65 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 5 | 82 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 39 | 90 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 39 | 92 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 39 | 49 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 39 | 189 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 79 | 165 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 63 | 63 | 9.5 |
| app-open | 180 | 180 | 27.3 |
| apply | 35 | 35 | 5.3 |
| chat | 39 | 39 | 5.9 |
| create-party-post | 5 | 5 | 0.8 |
| host-alerts-approve | 20 | 20 | 3.0 |
| lounge-scroll | 77 | 77 | 11.7 |
| my-page | 8 | 8 | 1.2 |
| post-detail | 168 | 168 | 25.5 |
| profile | 65 | 65 | 9.8 |

## Stage R5-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 913 | 192 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 565 | 168 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 127 | 110 | 0.00 | 0 | PASS |
| GET /users/me/parties | 886 | 63 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 543 | 85 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 64 | 48 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 31 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 133 | 65 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 133 | 78 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 133 | 79 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 133 | 66 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 42 | 52 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 91 | 85 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 51 | 174 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 10 | 74 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 10 | 110 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 78 | 79 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 78 | 66 | 0.00 | 0 | PASS |
| WS open /ws-chat | 78 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 78 | 100 | 0.00 | 0 | PASS |
| STOMP SEND echo | 135 | 137 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 91 | 91 | 7.0 |
| app-open | 360 | 360 | 27.5 |
| apply | 51 | 51 | 3.9 |
| chat | 78 | 78 | 6.0 |
| create-party-post | 10 | 10 | 0.8 |
| host-alerts-approve | 42 | 42 | 3.2 |
| lounge-scroll | 183 | 183 | 14.0 |
| my-page | 25 | 25 | 1.9 |
| post-detail | 351 | 351 | 26.9 |
| profile | 116 | 116 | 8.9 |

## Stage R5-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1114 | 257 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 766 | 209 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 162 | 144 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1080 | 91 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 719 | 105 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 106 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 41 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 166 | 98 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 166 | 99 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 166 | 106 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 166 | 100 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 44 | 79 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 122 | 77 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 74 | 288 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 172 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 10 | 175 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 10 | 165 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 85 | 105 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 85 | 103 | 0.00 | 0 | PASS |
| WS open /ws-chat | 85 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 85 | 156 | 0.00 | 0 | PASS |
| STOMP SEND echo | 161 | 150 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 122 | 122 | 7.5 |
| app-open | 450 | 450 | 27.5 |
| apply | 74 | 74 | 4.5 |
| chat | 85 | 85 | 5.2 |
| create-party-post | 10 | 10 | 0.6 |
| host-alerts-approve | 44 | 44 | 2.7 |
| lounge-scroll | 204 | 204 | 12.5 |
| my-page | 26 | 26 | 1.6 |
| post-detail | 471 | 471 | 28.8 |
| profile | 148 | 148 | 9.1 |

## Stage R5-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1358 | 498 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 872 | 405 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 187 | 301 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1338 | 182 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 806 | 185 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 69 | 55 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 39 | 87 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 212 | 176 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 212 | 185 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 212 | 197 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 212 | 184 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 68 | 139 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 144 | 165 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 76 | 561 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 414 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 22 | 184 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 22 | 217 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 118 | 268 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 118 | 200 | 0.00 | 0 | PASS |
| WS open /ws-chat | 118 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 118 | 360 | 0.00 | 0 | PASS |
| STOMP SEND echo | 232 | 433 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 144 | 144 | 7.4 |
| app-open | 540 | 540 | 27.6 |
| apply | 76 | 76 | 3.9 |
| chat | 118 | 118 | 6.0 |
| create-party-post | 22 | 22 | 1.1 |
| host-alerts-approve | 68 | 68 | 3.5 |
| lounge-scroll | 256 | 256 | 13.1 |
| my-page | 31 | 31 | 1.6 |
| post-detail | 522 | 522 | 26.7 |
| profile | 177 | 177 | 9.1 |

## Stage R5-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1975 | 8868 | 1.22 | 0 | FAIL |
| GET /posts/{uuid} | 830 | 8034 | 0.72 | 0 | FAIL |
| GET /posts/author/{uuid} | 159 | 5076 | 1.26 | 0 | FAIL |
| GET /users/me/parties | 1513 | 5799 | 0.99 | 0 | FAIL |
| GET /users/{uuid}/basic-info | 778 | 5360 | 0.64 | 0 | FAIL |
| POST /posts/img/thumbnail/par/download | 70 | 88 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 46 | 47 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 179 | 7122 | 0.56 | 0 | FAIL |
| GET /notification-center/received-applications | 179 | 5016 | 1.68 | 0 | FAIL |
| GET /notification-center/sent-applications | 179 | 6293 | 0.56 | 0 | FAIL |
| POST /notification-center/notices/read | 179 | 6278 | 1.68 | 0 | FAIL |
| POST /notification-center/received-applications/read | 53 | 5987 | 0.00 | 0 | FAIL |
| POST /notification-center/sent-applications/read | 126 | 6538 | 2.38 | 0 | FAIL |
| POST /parties/{uuid}/join-requests | 68 | 12560 | 4.41 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 3384 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 12 | 6167 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 12 | 3887 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 120 | 4698 | 0.00 | 0 | FAIL |
| POST /chat/rooms/{uuid}/read | 49 | 5797 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 120 | 803 | 0.00 | 0 | PASS |
| STOMP CONNECT | 120 | 4946 | 59.17 | 0 | FAIL |
| STOMP SEND echo | 68 | 4875 | 60.29 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 126 | 118 | 6.4 |
| app-open | 630 | 604 | 31.8 |
| apply | 69 | 65 | 3.5 |
| chat | 121 | 8 | 6.1 |
| create-party-post | 12 | 12 | 0.6 |
| host-alerts-approve | 53 | 49 | 2.7 |
| lounge-scroll | 255 | 249 | 12.9 |
| my-page | 23 | 22 | 1.2 |
| post-detail | 546 | 541 | 27.6 |
| profile | 144 | 140 | 7.3 |

