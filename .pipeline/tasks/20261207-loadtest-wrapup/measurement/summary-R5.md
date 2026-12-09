# Load test repetition R5

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R5-1 | 1 | 3.69 | 12.52 | PASS | all judged APIs within limits | - | 592/0 |
| R5-2 | 2 | 7.53 | 24.24 | PASS | all judged APIs within limits | - | 555/0 |
| R5-2.5 | 2.5 | 9.37 | 30.13 | PASS | all judged APIs within limits | - | 575/0 |
| R5-3 | 3 | 10.97 | 36.53 | PASS | all judged APIs within limits | - | 516/0 |
| R5-3.5 | 3.5 | 13.18 | 42.88 | PASS | all judged APIs within limits | - | 533/0 |
| R5-4 | 4 | 14.63 | 47.59 | PASS | all judged APIs within limits | - | 488/0 |
| R5-5 | 5 | 18.54 | 60.69 | PASS | all judged APIs within limits | - | 593/0 |
| R5-6 | 6 | 22.28 | 72.02 | PASS | all judged APIs within limits | - | 544/0 |
| R5-8 | 8 | 28.99 | 93.89 | PASS | all judged APIs within limits | - | 501/0 |
| R5-10 | 10 | 33.81 | 114.34 | FAIL | limit exceeded | STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts/{uuid}, GET /posts, POST /parties, GET /notification-center/notices, POST /chat/rooms/{uuid}/read, GET /users/me/parties, POST /notification-center/sent-applications/read, GET /users/{uuid}/basic-info, POST /posts, GET /notification-center/sent-applications, GET /chat/rooms/{uuid}/messages, POST /notification-center/notices/read, POST /notification-center/received-applications/read, GET /posts/author/{uuid}, GET /notification-center/received-applications, STOMP SEND echo, WS open /ws-chat | 561/0 |

## Stage R5-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 448 | 123 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 321 | 127 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 55 | 77 | 0.00 | 0 | PASS |
| GET /users/me/parties | 427 | 59 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 296 | 59 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 58 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 58 | 45 | 0.00 | 0 | PASS |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 70 | 62 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 70 | 77 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 70 | 64 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 70 | 58 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 18 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 52 | 60 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 27 | 301 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 5 | 64 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 5 | 78 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 31 | 52 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 31 | 59 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 31 | 47 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 31 | 102 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 64 | 118 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 52 | 52 | 7.8 |
| app-open | 180 | 180 | 27.1 |
| apply | 27 | 27 | 4.1 |
| chat | 31 | 31 | 4.7 |
| create-party-post | 5 | 5 | 0.8 |
| host-alerts-approve | 18 | 18 | 2.7 |
| lounge-scroll | 83 | 83 | 12.5 |
| my-page | 13 | 13 | 2.0 |
| post-detail | 206 | 206 | 31.0 |
| profile | 50 | 50 | 7.5 |

## Stage R5-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 944 | 110 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 605 | 122 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 128 | 77 | 0.00 | 0 | PASS |
| GET /users/me/parties | 862 | 53 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 569 | 53 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 46 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 137 | 59 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 137 | 50 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 137 | 59 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 137 | 54 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 36 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 101 | 62 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 61 | 138 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 12 | 74 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 12 | 88 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 65 | 67 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 65 | 62 | 0.00 | 0 | PASS |
| WS open /ws-chat | 65 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 65 | 100 | 0.00 | 0 | PASS |
| STOMP SEND echo | 118 | 85 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 101 | 101 | 7.5 |
| app-open | 360 | 360 | 26.6 |
| apply | 61 | 61 | 4.5 |
| chat | 65 | 65 | 4.8 |
| create-party-post | 12 | 12 | 0.9 |
| host-alerts-approve | 36 | 36 | 2.7 |
| lounge-scroll | 212 | 212 | 15.6 |
| my-page | 21 | 21 | 1.5 |
| post-detail | 369 | 369 | 27.2 |
| profile | 118 | 118 | 8.7 |

## Stage R5-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1156 | 112 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 792 | 117 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 162 | 79 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1060 | 54 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 734 | 53 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 78 | 55 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 173 | 59 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 173 | 53 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 173 | 58 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 173 | 53 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 47 | 55 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 126 | 54 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 73 | 146 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 173 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 12 | 65 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 12 | 80 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 74 | 66 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 74 | 58 | 0.00 | 0 | PASS |
| WS open /ws-chat | 74 | 54 | 0.00 | 0 | PASS |
| STOMP CONNECT | 74 | 83 | 0.00 | 0 | PASS |
| STOMP SEND echo | 148 | 78 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 126 | 126 | 7.5 |
| app-open | 450 | 450 | 26.7 |
| apply | 73 | 73 | 4.3 |
| chat | 74 | 74 | 4.4 |
| create-party-post | 12 | 12 | 0.7 |
| host-alerts-approve | 47 | 47 | 2.8 |
| lounge-scroll | 244 | 244 | 14.5 |
| my-page | 22 | 22 | 1.3 |
| post-detail | 484 | 484 | 28.7 |
| profile | 155 | 155 | 9.2 |

## Stage R5-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1362 | 111 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 932 | 121 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 177 | 75 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1313 | 55 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 817 | 54 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 69 | 52 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 27 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 223 | 53 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 223 | 52 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 223 | 67 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 223 | 57 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 52 | 39 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 171 | 57 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 82 | 145 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 196 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 9 | 119 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 9 | 120 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 112 | 75 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 112 | 68 | 0.00 | 0 | PASS |
| WS open /ws-chat | 112 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 112 | 91 | 0.00 | 0 | PASS |
| STOMP SEND echo | 214 | 80 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 171 | 171 | 8.7 |
| app-open | 540 | 540 | 27.4 |
| apply | 82 | 82 | 4.2 |
| chat | 112 | 112 | 5.7 |
| create-party-post | 9 | 9 | 0.5 |
| host-alerts-approve | 52 | 52 | 2.6 |
| lounge-scroll | 273 | 273 | 13.8 |
| my-page | 35 | 35 | 1.8 |
| post-detail | 543 | 543 | 27.5 |
| profile | 157 | 157 | 8.0 |

## Stage R5-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1625 | 111 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1127 | 124 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 212 | 79 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1529 | 58 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1007 | 56 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 67 | 54 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 38 | 50 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 249 | 57 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 249 | 53 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 249 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 249 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 59 | 54 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 190 | 57 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 99 | 168 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 191 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 25 | 68 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 25 | 77 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 122 | 76 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 122 | 58 | 0.00 | 0 | PASS |
| WS open /ws-chat | 122 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 122 | 89 | 0.00 | 0 | PASS |
| STOMP SEND echo | 230 | 87 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 190 | 190 | 8.0 |
| app-open | 630 | 630 | 26.5 |
| apply | 99 | 99 | 4.2 |
| chat | 122 | 122 | 5.1 |
| create-party-post | 25 | 25 | 1.1 |
| host-alerts-approve | 59 | 59 | 2.5 |
| lounge-scroll | 340 | 340 | 14.3 |
| my-page | 30 | 30 | 1.3 |
| post-detail | 682 | 682 | 28.7 |
| profile | 196 | 196 | 8.3 |

## Stage R5-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1814 | 113 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1202 | 130 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 251 | 86 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1754 | 60 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1131 | 61 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 55 | 242 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 33 | 56 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 262 | 60 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 262 | 59 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 262 | 64 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 262 | 55 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 71 | 50 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 191 | 56 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 113 | 155 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 22 | 66 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 22 | 93 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 146 | 88 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 146 | 73 | 0.00 | 0 | PASS |
| WS open /ws-chat | 146 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 146 | 92 | 0.00 | 0 | PASS |
| STOMP SEND echo | 275 | 89 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 191 | 191 | 7.3 |
| app-open | 720 | 720 | 27.3 |
| apply | 113 | 113 | 4.3 |
| chat | 146 | 146 | 5.5 |
| create-party-post | 22 | 22 | 0.8 |
| host-alerts-approve | 71 | 71 | 2.7 |
| lounge-scroll | 352 | 352 | 13.4 |
| my-page | 47 | 47 | 1.8 |
| post-detail | 747 | 747 | 28.4 |
| profile | 224 | 224 | 8.5 |

## Stage R5-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2291 | 134 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1580 | 191 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 284 | 116 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2167 | 81 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1407 | 87 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 82 | 213 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 47 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 372 | 84 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 372 | 94 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 372 | 100 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 372 | 94 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 98 | 72 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 274 | 77 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 145 | 231 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 236 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 31 | 78 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 31 | 123 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 168 | 110 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 168 | 95 | 0.00 | 0 | PASS |
| WS open /ws-chat | 168 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 168 | 149 | 0.00 | 0 | PASS |
| STOMP SEND echo | 325 | 119 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 274 | 274 | 8.2 |
| app-open | 900 | 900 | 27.0 |
| apply | 145 | 145 | 4.3 |
| chat | 168 | 168 | 5.0 |
| create-party-post | 31 | 31 | 0.9 |
| host-alerts-approve | 98 | 98 | 2.9 |
| lounge-scroll | 460 | 460 | 13.8 |
| my-page | 41 | 41 | 1.2 |
| post-detail | 957 | 957 | 28.7 |
| profile | 264 | 264 | 7.9 |

## Stage R5-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2739 | 188 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1860 | 243 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 374 | 178 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2621 | 101 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1724 | 102 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 198 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 43 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 412 | 101 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 412 | 100 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 412 | 107 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 412 | 103 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 106 | 107 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 306 | 91 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 157 | 259 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 328 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 31 | 136 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 31 | 209 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 215 | 128 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 215 | 107 | 0.00 | 0 | PASS |
| WS open /ws-chat | 215 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 215 | 173 | 0.00 | 0 | PASS |
| STOMP SEND echo | 389 | 170 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 306 | 306 | 7.6 |
| app-open | 1080 | 1080 | 26.9 |
| apply | 157 | 157 | 3.9 |
| chat | 215 | 215 | 5.4 |
| create-party-post | 31 | 31 | 0.8 |
| host-alerts-approve | 106 | 106 | 2.6 |
| lounge-scroll | 548 | 548 | 13.7 |
| my-page | 63 | 63 | 1.6 |
| post-detail | 1159 | 1159 | 28.9 |
| profile | 345 | 345 | 8.6 |

## Stage R5-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3620 | 450 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2359 | 620 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 494 | 398 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3480 | 233 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2220 | 224 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 62 | 233 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 29 | 127 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 536 | 268 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 536 | 278 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 536 | 299 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 536 | 281 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 147 | 279 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 389 | 257 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 196 | 760 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 10 | 1097 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 40 | 317 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 40 | 402 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 281 | 431 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 281 | 309 | 0.00 | 0 | PASS |
| WS open /ws-chat | 281 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 281 | 381 | 0.00 | 0 | PASS |
| STOMP SEND echo | 547 | 405 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 389 | 389 | 7.5 |
| app-open | 1439 | 1439 | 27.6 |
| apply | 196 | 196 | 3.8 |
| chat | 281 | 281 | 5.4 |
| create-party-post | 40 | 40 | 0.8 |
| host-alerts-approve | 147 | 147 | 2.8 |
| lounge-scroll | 702 | 702 | 13.5 |
| my-page | 108 | 108 | 2.1 |
| post-detail | 1477 | 1477 | 28.3 |
| profile | 439 | 439 | 8.4 |

## Stage R5-10

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 5032 | 4650 | 0.04 | 0 | FAIL |
| GET /posts/{uuid} | 2773 | 4714 | 0.04 | 0 | FAIL |
| GET /posts/author/{uuid} | 533 | 3829 | 0.00 | 0 | FAIL |
| GET /users/me/parties | 4286 | 4086 | 0.02 | 0 | FAIL |
| GET /users/{uuid}/basic-info | 2522 | 4011 | 0.00 | 0 | FAIL |
| POST /posts/img/thumbnail/par/download | 73 | 195 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 36 | 452 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 625 | 4505 | 0.16 | 0 | FAIL |
| GET /notification-center/received-applications | 625 | 3712 | 0.16 | 0 | FAIL |
| GET /notification-center/sent-applications | 625 | 3989 | 0.00 | 0 | FAIL |
| POST /notification-center/notices/read | 625 | 3895 | 0.00 | 0 | FAIL |
| POST /notification-center/received-applications/read | 176 | 3882 | 0.00 | 0 | FAIL |
| POST /notification-center/sent-applications/read | 449 | 4075 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests | 276 | 5706 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 7 | 5190 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 50 | 4568 | 0.00 | 0 | FAIL |
| POST /posts | 50 | 3999 | 0.00 | 0 | FAIL |
| GET /chat/rooms/{uuid}/messages | 318 | 3982 | 0.00 | 0 | FAIL |
| POST /chat/rooms/{uuid}/read | 295 | 4139 | 0.00 | 0 | FAIL |
| WS open /ws-chat | 318 | 1746 | 0.00 | 0 | FAIL |
| STOMP CONNECT | 318 | 4193 | 7.23 | 0 | FAIL |
| STOMP SEND echo | 570 | 3277 | 0.18 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 449 | 447 | 7.3 |
| app-open | 1800 | 1797 | 29.4 |
| apply | 276 | 276 | 4.5 |
| chat | 318 | 294 | 5.2 |
| create-party-post | 50 | 50 | 0.8 |
| host-alerts-approve | 176 | 176 | 2.9 |
| lounge-scroll | 799 | 799 | 13.1 |
| my-page | 90 | 90 | 1.5 |
| post-detail | 1663 | 1662 | 27.2 |
| profile | 494 | 494 | 8.1 |

