# Load test repetition R3

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R3-1 | 1 | 3.55 | 11.67 | PASS | all judged APIs within limits | - | 436/0 |
| R3-2 | 2 | 7.19 | 24.61 | PASS | all judged APIs within limits | - | 474/0 |
| R3-2.5 | 2.5 | 9.06 | 30.61 | PASS | all judged APIs within limits | - | 600/11 |
| R3-3 | 3 | 10.74 | 35.50 | PASS | all judged APIs within limits | - | 486/0 |
| R3-3.5 | 3.5 | 12.98 | 42.51 | PASS | all judged APIs within limits | - | 494/0 |
| R3-4 | 4 | 13.91 | 45.42 | PASS | all judged APIs within limits | - | 380/0 |
| R3-5 | 5 | 18.64 | 60.68 | PASS | all judged APIs within limits | - | 539/0 |
| R3-6 | 6 | 21.71 | 70.94 | PASS | all judged APIs within limits | - | 481/0 |
| R3-8 | 8 | 29.07 | 94.61 | PASS | all judged APIs within limits | - | 542/0 |
| R3-10 | 10 | 33.07 | 114.28 | FAIL | limit exceeded | STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts/{uuid}, POST /chat/rooms/{uuid}/read, GET /posts, POST /notification-center/received-applications/read, GET /notification-center/notices, GET /posts/author/{uuid}, GET /notification-center/sent-applications, POST /notification-center/sent-applications/read, POST /notification-center/notices/read, GET /users/me/parties, GET /users/{uuid}/basic-info, GET /chat/rooms/{uuid}/messages, GET /notification-center/received-applications, STOMP SEND echo, WS open /ws-chat | 488/0 |

## Stage R3-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 446 | 119 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 293 | 124 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 58 | 79 | 0.00 | 0 | PASS |
| GET /users/me/parties | 427 | 58 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 286 | 55 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 56 | 259 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 28 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 56 | 61 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 56 | 55 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 56 | 53 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 56 | 53 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 14 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 42 | 63 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests | 31 | 139 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 5 | 74 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 5 | 76 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 31 | 57 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 31 | 54 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 31 | 48 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 31 | 97 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 62 | 87 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 42 | 42 | 6.6 |
| app-open | 180 | 180 | 28.2 |
| apply | 31 | 31 | 4.9 |
| chat | 31 | 31 | 4.9 |
| create-party-post | 5 | 5 | 0.8 |
| host-alerts-approve | 14 | 14 | 2.2 |
| lounge-scroll | 81 | 81 | 12.7 |
| my-page | 15 | 15 | 2.3 |
| post-detail | 194 | 194 | 30.4 |
| profile | 46 | 46 | 7.2 |

## Stage R3-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 890 | 119 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 606 | 121 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 121 | 78 | 0.00 | 0 | PASS |
| GET /users/me/parties | 886 | 55 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 538 | 58 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 66 | 54 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 54 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 151 | 60 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 151 | 58 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 151 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 151 | 55 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 40 | 41 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 111 | 57 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 50 | 145 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 14 | 60 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 14 | 81 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 76 | 68 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 76 | 89 | 0.00 | 0 | PASS |
| WS open /ws-chat | 76 | 48 | 0.00 | 0 | PASS |
| STOMP CONNECT | 76 | 101 | 0.00 | 0 | PASS |
| STOMP SEND echo | 151 | 117 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 111 | 111 | 8.6 |
| app-open | 360 | 360 | 27.8 |
| apply | 51 | 51 | 3.9 |
| chat | 76 | 76 | 5.9 |
| create-party-post | 14 | 14 | 1.1 |
| host-alerts-approve | 40 | 40 | 3.1 |
| lounge-scroll | 156 | 156 | 12.0 |
| my-page | 21 | 21 | 1.6 |
| post-detail | 355 | 355 | 27.4 |
| profile | 111 | 111 | 8.6 |

## Stage R3-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1115 | 128 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 760 | 143 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 153 | 115 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1098 | 62 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 685 | 61 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 82 | 50 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 37 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 188 | 95 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 188 | 93 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 188 | 75 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 188 | 67 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 53 | 45 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 135 | 65 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 65 | 158 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 525 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 12 | 83 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 12 | 88 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 93 | 93 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 93 | 95 | 0.00 | 0 | PASS |
| WS open /ws-chat | 93 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 93 | 112 | 0.00 | 0 | PASS |
| STOMP SEND echo | 178 | 104 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 135 | 135 | 8.3 |
| app-open | 450 | 450 | 27.6 |
| apply | 65 | 65 | 4.0 |
| chat | 93 | 93 | 5.7 |
| create-party-post | 12 | 12 | 0.7 |
| host-alerts-approve | 53 | 53 | 3.2 |
| lounge-scroll | 203 | 203 | 12.4 |
| my-page | 21 | 21 | 1.3 |
| post-detail | 455 | 455 | 27.9 |
| profile | 144 | 144 | 8.8 |

## Stage R3-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1350 | 111 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 916 | 127 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 155 | 86 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1309 | 56 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 816 | 60 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 58 | 91 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 200 | 57 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 200 | 51 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 200 | 59 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 200 | 51 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 47 | 44 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 153 | 55 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 87 | 136 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 13 | 83 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 13 | 108 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 108 | 79 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 108 | 66 | 0.00 | 0 | PASS |
| WS open /ws-chat | 108 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 108 | 91 | 0.00 | 0 | PASS |
| STOMP SEND echo | 206 | 83 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 153 | 153 | 7.9 |
| app-open | 540 | 540 | 27.9 |
| apply | 87 | 87 | 4.5 |
| chat | 108 | 108 | 5.6 |
| create-party-post | 13 | 13 | 0.7 |
| host-alerts-approve | 47 | 47 | 2.4 |
| lounge-scroll | 257 | 257 | 13.3 |
| my-page | 29 | 29 | 1.5 |
| post-detail | 558 | 558 | 28.9 |
| profile | 142 | 142 | 7.3 |

## Stage R3-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1593 | 116 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1089 | 139 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 220 | 89 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1543 | 62 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1006 | 70 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 62 | 85 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 42 | 49 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 234 | 75 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 234 | 62 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 234 | 73 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 234 | 67 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 47 | 71 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 187 | 80 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 106 | 197 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 15 | 138 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 15 | 89 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 134 | 87 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 134 | 65 | 0.00 | 0 | PASS |
| WS open /ws-chat | 134 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 134 | 96 | 0.00 | 0 | PASS |
| STOMP SEND echo | 254 | 99 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 187 | 187 | 8.0 |
| app-open | 630 | 630 | 27.0 |
| apply | 106 | 106 | 4.5 |
| chat | 134 | 134 | 5.7 |
| create-party-post | 15 | 15 | 0.6 |
| host-alerts-approve | 47 | 47 | 2.0 |
| lounge-scroll | 318 | 318 | 13.6 |
| my-page | 36 | 36 | 1.5 |
| post-detail | 660 | 660 | 28.2 |
| profile | 204 | 204 | 8.7 |

## Stage R3-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1804 | 111 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1165 | 133 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 207 | 80 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1727 | 58 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1046 | 60 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 50 | 234 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 26 | 55 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 240 | 56 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 240 | 64 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 240 | 67 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 240 | 67 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 75 | 73 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 165 | 58 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 117 | 171 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 185 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 21 | 98 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 21 | 115 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 133 | 94 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 133 | 69 | 0.00 | 0 | PASS |
| WS open /ws-chat | 133 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 133 | 91 | 0.00 | 0 | PASS |
| STOMP SEND echo | 258 | 84 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 165 | 165 | 6.6 |
| app-open | 720 | 720 | 28.8 |
| apply | 117 | 117 | 4.7 |
| chat | 133 | 133 | 5.3 |
| create-party-post | 21 | 21 | 0.8 |
| host-alerts-approve | 75 | 75 | 3.0 |
| lounge-scroll | 343 | 343 | 13.7 |
| my-page | 28 | 28 | 1.1 |
| post-detail | 709 | 709 | 28.3 |
| profile | 192 | 192 | 7.7 |

## Stage R3-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2288 | 120 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1559 | 170 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 322 | 102 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2171 | 75 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1430 | 82 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 75 | 216 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 43 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 362 | 71 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 362 | 84 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 362 | 87 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 362 | 85 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 85 | 59 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 277 | 74 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 146 | 208 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 227 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 21 | 70 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 21 | 104 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 175 | 96 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 175 | 84 | 0.00 | 0 | PASS |
| WS open /ws-chat | 175 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 175 | 118 | 0.00 | 0 | PASS |
| STOMP SEND echo | 335 | 114 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 277 | 277 | 8.3 |
| app-open | 900 | 900 | 26.8 |
| apply | 146 | 146 | 4.4 |
| chat | 175 | 175 | 5.2 |
| create-party-post | 21 | 21 | 0.6 |
| host-alerts-approve | 85 | 85 | 2.5 |
| lounge-scroll | 467 | 467 | 13.9 |
| my-page | 55 | 55 | 1.6 |
| post-detail | 937 | 937 | 27.9 |
| profile | 292 | 292 | 8.7 |

## Stage R3-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2704 | 202 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1812 | 287 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 354 | 180 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2627 | 109 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1666 | 108 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 196 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 53 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 401 | 105 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 401 | 105 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 401 | 113 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 401 | 110 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 112 | 102 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 289 | 105 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 153 | 369 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 289 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 35 | 501 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 35 | 902 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 216 | 170 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 216 | 125 | 0.00 | 0 | PASS |
| WS open /ws-chat | 216 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 216 | 164 | 0.00 | 0 | PASS |
| STOMP SEND echo | 407 | 186 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 289 | 289 | 7.4 |
| app-open | 1080 | 1080 | 27.6 |
| apply | 153 | 153 | 3.9 |
| chat | 216 | 216 | 5.5 |
| create-party-post | 35 | 35 | 0.9 |
| host-alerts-approve | 112 | 112 | 2.9 |
| lounge-scroll | 509 | 509 | 13.0 |
| my-page | 50 | 50 | 1.3 |
| post-detail | 1134 | 1134 | 29.0 |
| profile | 329 | 329 | 8.4 |

## Stage R3-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3601 | 422 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2430 | 624 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 480 | 399 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3481 | 214 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2247 | 220 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 65 | 278 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 27 | 57 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 550 | 261 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 550 | 217 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 550 | 298 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 550 | 286 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 152 | 206 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 398 | 202 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 211 | 715 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 888 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 53 | 297 | 0.00 | 0 | PASS |
| POST /posts | 53 | 320 | 0.00 | 0 | PASS |
| GET /chat/rooms/{uuid}/messages | 274 | 402 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 274 | 297 | 0.00 | 0 | PASS |
| WS open /ws-chat | 274 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 274 | 368 | 0.00 | 0 | PASS |
| STOMP SEND echo | 532 | 386 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 398 | 398 | 7.6 |
| app-open | 1440 | 1440 | 27.5 |
| apply | 211 | 211 | 4.0 |
| chat | 274 | 274 | 5.2 |
| create-party-post | 53 | 53 | 1.0 |
| host-alerts-approve | 152 | 152 | 2.9 |
| lounge-scroll | 668 | 668 | 12.8 |
| my-page | 70 | 70 | 1.3 |
| post-detail | 1519 | 1519 | 29.0 |
| profile | 447 | 447 | 8.5 |

## Stage R3-10

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 5317 | 5194 | 0.08 | 0 | FAIL |
| GET /posts/{uuid} | 2655 | 5409 | 0.00 | 0 | FAIL |
| GET /posts/author/{uuid} | 495 | 4786 | 0.00 | 0 | FAIL |
| GET /users/me/parties | 4332 | 4579 | 0.02 | 0 | FAIL |
| GET /users/{uuid}/basic-info | 2417 | 4529 | 0.00 | 0 | FAIL |
| POST /posts/img/thumbnail/par/download | 66 | 458 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 26 | 158 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 599 | 4957 | 0.00 | 0 | FAIL |
| GET /notification-center/received-applications | 599 | 4388 | 0.00 | 0 | FAIL |
| GET /notification-center/sent-applications | 599 | 4759 | 0.33 | 0 | FAIL |
| POST /notification-center/notices/read | 599 | 4585 | 0.00 | 0 | FAIL |
| POST /notification-center/received-applications/read | 156 | 5104 | 0.00 | 0 | FAIL |
| POST /notification-center/sent-applications/read | 443 | 4745 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests | 275 | 7183 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 4 | 6891 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 46 | 5054 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 46 | 4355 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 343 | 4486 | 0.00 | 0 | FAIL |
| POST /chat/rooms/{uuid}/read | 305 | 5258 | 0.00 | 0 | FAIL |
| WS open /ws-chat | 343 | 2385 | 0.00 | 0 | FAIL |
| STOMP CONNECT | 343 | 4670 | 11.08 | 0 | FAIL |
| STOMP SEND echo | 563 | 3666 | 1.42 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 443 | 441 | 7.4 |
| app-open | 1800 | 1797 | 30.0 |
| apply | 275 | 275 | 4.6 |
| chat | 343 | 296 | 5.7 |
| create-party-post | 46 | 46 | 0.8 |
| host-alerts-approve | 156 | 156 | 2.6 |
| lounge-scroll | 801 | 800 | 13.3 |
| my-page | 85 | 85 | 1.4 |
| post-detail | 1602 | 1602 | 26.7 |
| profile | 455 | 455 | 7.6 |

