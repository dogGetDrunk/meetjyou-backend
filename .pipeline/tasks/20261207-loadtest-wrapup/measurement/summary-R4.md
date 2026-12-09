# Load test repetition R4

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R4-1 | 1 | 3.88 | 12.67 | PASS | all judged APIs within limits | - | 600/18 |
| R4-2 | 2 | 7.11 | 24.19 | PASS | all judged APIs within limits | - | 542/0 |
| R4-2.5 | 2.5 | 9.48 | 30.47 | PASS | all judged APIs within limits | - | 564/0 |
| R4-3 | 3 | 10.95 | 36.06 | PASS | all judged APIs within limits | - | 546/0 |
| R4-3.5 | 3.5 | 12.73 | 41.45 | PASS | all judged APIs within limits | - | 506/0 |
| R4-4 | 4 | 14.44 | 47.96 | PASS | all judged APIs within limits | - | 561/0 |
| R4-5 | 5 | 18.68 | 59.63 | PASS | all judged APIs within limits | - | 508/0 |
| R4-6 | 6 | 21.64 | 70.87 | PASS | all judged APIs within limits | - | 486/0 |
| R4-8 | 8 | 29.84 | 95.89 | PASS | all judged APIs within limits | - | 538/0 |
| R4-10 | 10 | 34.06 | 113.86 | FAIL | limit exceeded | STOMP CONNECT, POST /parties/{uuid}/join-requests, POST /parties, GET /posts/{uuid}, POST /chat/rooms/{uuid}/read, GET /posts, POST /notification-center/sent-applications/read, GET /notification-center/sent-applications, GET /notification-center/notices, POST /posts, GET /chat/rooms/{uuid}/messages, POST /notification-center/received-applications/read, POST /notification-center/notices/read, GET /posts/author/{uuid}, GET /users/me/parties, GET /notification-center/received-applications, GET /users/{uuid}/basic-info, STOMP SEND echo, WS open /ws-chat | 503/0 |

## Stage R4-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 459 | 117 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 300 | 122 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 77 | 76 | 0.00 | 0 | PASS |
| GET /users/me/parties | 441 | 55 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 318 | 57 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 72 | 58 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 42 | 55 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 64 | 58 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 64 | 50 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 64 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 64 | 54 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 16 | 89 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 48 | 61 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests | 15 | 152 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 5 | 75 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 5 | 70 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 38 | 53 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 38 | 59 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 38 | 47 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 38 | 84 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 75 | 82 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 48 | 48 | 6.9 |
| app-open | 180 | 180 | 25.8 |
| apply | 15 | 15 | 2.1 |
| chat | 38 | 38 | 5.4 |
| create-party-post | 5 | 5 | 0.7 |
| host-alerts-approve | 16 | 16 | 2.3 |
| lounge-scroll | 94 | 94 | 13.4 |
| my-page | 20 | 20 | 2.9 |
| post-detail | 215 | 215 | 30.8 |
| profile | 68 | 68 | 9.7 |

## Stage R4-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 893 | 112 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 575 | 117 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 111 | 76 | 0.00 | 0 | PASS |
| GET /users/me/parties | 901 | 54 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 530 | 53 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 67 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 37 | 45 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 132 | 57 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 132 | 50 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 132 | 59 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 132 | 50 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 32 | 47 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 100 | 57 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 50 | 141 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 13 | 88 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 13 | 73 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 84 | 66 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 84 | 53 | 0.00 | 0 | PASS |
| WS open /ws-chat | 84 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 84 | 88 | 0.00 | 0 | PASS |
| STOMP SEND echo | 163 | 84 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 100 | 100 | 7.8 |
| app-open | 360 | 360 | 28.1 |
| apply | 50 | 50 | 3.9 |
| chat | 84 | 84 | 6.6 |
| create-party-post | 13 | 13 | 1.0 |
| host-alerts-approve | 32 | 32 | 2.5 |
| lounge-scroll | 160 | 160 | 12.5 |
| my-page | 18 | 18 | 1.4 |
| post-detail | 363 | 363 | 28.4 |
| profile | 99 | 99 | 7.7 |

## Stage R4-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1174 | 109 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 786 | 117 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 159 | 73 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1071 | 54 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 721 | 53 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 77 | 47 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 37 | 50 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 180 | 55 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 180 | 53 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 180 | 56 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 180 | 49 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 43 | 40 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 137 | 53 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 63 | 137 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 172 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 9 | 65 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 9 | 69 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 81 | 78 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 81 | 62 | 0.00 | 0 | PASS |
| WS open /ws-chat | 81 | 48 | 0.00 | 0 | PASS |
| STOMP CONNECT | 81 | 81 | 0.00 | 0 | PASS |
| STOMP SEND echo | 153 | 81 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 137 | 137 | 8.0 |
| app-open | 450 | 450 | 26.4 |
| apply | 63 | 63 | 3.7 |
| chat | 81 | 81 | 4.7 |
| create-party-post | 9 | 9 | 0.5 |
| host-alerts-approve | 43 | 43 | 2.5 |
| lounge-scroll | 265 | 265 | 15.5 |
| my-page | 34 | 34 | 2.0 |
| post-detail | 485 | 485 | 28.4 |
| profile | 139 | 139 | 8.1 |

## Stage R4-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1346 | 111 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 905 | 120 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 193 | 74 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1328 | 54 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 850 | 54 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 63 | 141 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 28 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 197 | 55 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 197 | 51 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 197 | 58 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 197 | 53 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 52 | 52 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 145 | 51 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 76 | 140 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 176 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 12 | 72 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 12 | 80 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 118 | 78 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 118 | 60 | 0.00 | 0 | PASS |
| WS open /ws-chat | 118 | 48 | 0.00 | 0 | PASS |
| STOMP CONNECT | 118 | 88 | 0.00 | 0 | PASS |
| STOMP SEND echo | 218 | 84 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 145 | 145 | 7.4 |
| app-open | 540 | 540 | 27.4 |
| apply | 76 | 76 | 3.9 |
| chat | 118 | 118 | 6.0 |
| create-party-post | 12 | 12 | 0.6 |
| host-alerts-approve | 52 | 52 | 2.6 |
| lounge-scroll | 254 | 254 | 12.9 |
| my-page | 33 | 33 | 1.7 |
| post-detail | 564 | 564 | 28.6 |
| profile | 177 | 177 | 9.0 |

## Stage R4-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1600 | 116 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1065 | 131 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 218 | 84 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1507 | 58 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 975 | 63 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 68 | 69 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 27 | 45 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 236 | 63 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 236 | 56 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 236 | 65 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 236 | 68 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 64 | 52 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 172 | 61 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 113 | 155 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 191 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 25 | 72 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 25 | 85 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 111 | 86 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 111 | 66 | 0.00 | 0 | PASS |
| WS open /ws-chat | 111 | 50 | 0.00 | 0 | PASS |
| STOMP CONNECT | 111 | 95 | 0.00 | 0 | PASS |
| STOMP SEND echo | 212 | 95 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 172 | 172 | 7.5 |
| app-open | 630 | 630 | 27.5 |
| apply | 113 | 113 | 4.9 |
| chat | 111 | 111 | 4.8 |
| create-party-post | 25 | 25 | 1.1 |
| host-alerts-approve | 64 | 64 | 2.8 |
| lounge-scroll | 315 | 315 | 13.7 |
| my-page | 27 | 27 | 1.2 |
| post-detail | 633 | 633 | 27.6 |
| profile | 202 | 202 | 8.8 |

## Stage R4-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1812 | 112 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1204 | 132 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 231 | 95 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1754 | 58 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1074 | 62 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 77 | 231 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 31 | 45 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 287 | 64 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 287 | 57 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 287 | 58 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 287 | 62 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 73 | 54 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 214 | 58 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 113 | 181 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 211 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 20 | 76 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 20 | 86 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 147 | 82 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 147 | 79 | 0.00 | 0 | PASS |
| WS open /ws-chat | 147 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 147 | 99 | 0.00 | 0 | PASS |
| STOMP SEND echo | 272 | 91 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 214 | 214 | 8.2 |
| app-open | 720 | 720 | 27.7 |
| apply | 113 | 113 | 4.3 |
| chat | 147 | 147 | 5.7 |
| create-party-post | 20 | 20 | 0.8 |
| host-alerts-approve | 73 | 73 | 2.8 |
| lounge-scroll | 352 | 352 | 13.5 |
| my-page | 37 | 37 | 1.4 |
| post-detail | 709 | 709 | 27.3 |
| profile | 215 | 215 | 8.3 |

## Stage R4-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2305 | 135 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1557 | 185 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 328 | 113 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2145 | 81 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1462 | 86 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 64 | 186 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 40 | 44 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 335 | 82 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 335 | 89 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 335 | 95 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 335 | 91 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 84 | 85 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 251 | 80 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 151 | 243 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 368 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 25 | 116 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 25 | 134 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 160 | 94 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 160 | 92 | 0.00 | 0 | PASS |
| WS open /ws-chat | 160 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 160 | 132 | 0.00 | 0 | PASS |
| STOMP SEND echo | 314 | 141 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 251 | 251 | 7.5 |
| app-open | 900 | 900 | 26.8 |
| apply | 151 | 151 | 4.5 |
| chat | 160 | 160 | 4.8 |
| create-party-post | 25 | 25 | 0.7 |
| host-alerts-approve | 84 | 84 | 2.5 |
| lounge-scroll | 480 | 480 | 14.3 |
| my-page | 55 | 55 | 1.6 |
| post-detail | 963 | 963 | 28.6 |
| profile | 293 | 293 | 8.7 |

## Stage R4-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2710 | 193 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1749 | 262 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 367 | 174 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2649 | 102 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1648 | 104 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 66 | 211 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 37 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 387 | 103 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 387 | 104 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 387 | 110 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 387 | 106 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 100 | 96 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 287 | 98 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 170 | 293 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 5 | 483 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 27 | 136 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 27 | 135 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 231 | 119 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 231 | 107 | 0.00 | 0 | PASS |
| WS open /ws-chat | 231 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 231 | 165 | 0.00 | 0 | PASS |
| STOMP SEND echo | 442 | 170 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 287 | 287 | 7.4 |
| app-open | 1080 | 1080 | 27.7 |
| apply | 170 | 170 | 4.4 |
| chat | 231 | 231 | 5.9 |
| create-party-post | 27 | 27 | 0.7 |
| host-alerts-approve | 100 | 100 | 2.6 |
| lounge-scroll | 523 | 523 | 13.4 |
| my-page | 62 | 62 | 1.6 |
| post-detail | 1080 | 1080 | 27.7 |
| profile | 336 | 336 | 8.6 |

## Stage R4-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3691 | 511 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2464 | 747 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 507 | 483 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3511 | 293 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2295 | 297 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 71 | 338 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 40 | 136 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 535 | 311 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 535 | 303 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 535 | 316 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 535 | 305 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 144 | 249 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 391 | 267 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 205 | 860 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 5 | 1109 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 49 | 325 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 49 | 487 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 291 | 428 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 291 | 328 | 0.00 | 0 | PASS |
| WS open /ws-chat | 291 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 291 | 463 | 0.00 | 0 | PASS |
| STOMP SEND echo | 534 | 428 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 391 | 391 | 7.3 |
| app-open | 1440 | 1440 | 26.8 |
| apply | 205 | 205 | 3.8 |
| chat | 291 | 291 | 5.4 |
| create-party-post | 49 | 49 | 0.9 |
| host-alerts-approve | 144 | 144 | 2.7 |
| lounge-scroll | 762 | 762 | 14.2 |
| my-page | 72 | 72 | 1.3 |
| post-detail | 1546 | 1546 | 28.8 |
| profile | 472 | 472 | 8.8 |

## Stage R4-10

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 5160 | 4716 | 0.04 | 0 | FAIL |
| GET /posts/{uuid} | 2754 | 4901 | 0.00 | 0 | FAIL |
| GET /posts/author/{uuid} | 545 | 4120 | 0.00 | 0 | FAIL |
| GET /users/me/parties | 4256 | 4088 | 0.02 | 0 | FAIL |
| GET /users/{uuid}/basic-info | 2531 | 3916 | 0.04 | 0 | FAIL |
| POST /posts/img/thumbnail/par/download | 63 | 311 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 33 | 85 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 616 | 4376 | 0.00 | 0 | FAIL |
| GET /notification-center/received-applications | 616 | 3971 | 0.16 | 0 | FAIL |
| GET /notification-center/sent-applications | 616 | 4414 | 0.00 | 0 | FAIL |
| POST /notification-center/notices/read | 616 | 4197 | 0.00 | 0 | FAIL |
| POST /notification-center/received-applications/read | 186 | 4284 | 0.00 | 0 | FAIL |
| POST /notification-center/sent-applications/read | 430 | 4559 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests | 259 | 6835 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 6193 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 58 | 5271 | 0.00 | 0 | FAIL |
| POST /posts | 58 | 4323 | 0.00 | 0 | FAIL |
| GET /chat/rooms/{uuid}/messages | 299 | 4303 | 0.00 | 0 | FAIL |
| POST /chat/rooms/{uuid}/read | 274 | 4807 | 0.00 | 0 | FAIL |
| WS open /ws-chat | 299 | 1926 | 0.00 | 0 | FAIL |
| STOMP CONNECT | 299 | 4398 | 8.36 | 0 | FAIL |
| STOMP SEND echo | 523 | 3502 | 0.19 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 430 | 429 | 7.0 |
| app-open | 1800 | 1799 | 29.2 |
| apply | 259 | 258 | 4.2 |
| chat | 299 | 272 | 4.9 |
| create-party-post | 58 | 58 | 0.9 |
| host-alerts-approve | 186 | 186 | 3.0 |
| lounge-scroll | 857 | 856 | 13.9 |
| my-page | 78 | 78 | 1.3 |
| post-detail | 1694 | 1694 | 27.5 |
| profile | 500 | 500 | 8.1 |

