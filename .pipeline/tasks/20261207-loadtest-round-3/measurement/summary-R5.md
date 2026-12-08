# Load test repetition R5

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R5-1 | 1 | 3.63 | 12.63 | PASS | all judged APIs within limits | - | 521/0 |
| R5-2 | 2 | 7.37 | 24.27 | PASS | all judged APIs within limits | - | 501/0 |
| R5-2.5 | 2.5 | 9.14 | 29.64 | PASS | all judged APIs within limits | - | 466/0 |
| R5-3 | 3 | 10.85 | 37.09 | PASS | all judged APIs within limits | - | 460/0 |
| R5-3.5 | 3.5 | 12.66 | 41.52 | PASS | all judged APIs within limits | - | 522/0 |
| R5-4 | 4 | 14.52 | 47.24 | PASS | all judged APIs within limits | - | 533/0 |
| R5-5 | 5 | 18.18 | 59.19 | PASS | all judged APIs within limits | - | 502/0 |
| R5-6 | 6 | 22.48 | 72.43 | PASS | all judged APIs within limits | - | 475/0 |
| R5-8 | 8 | 28.99 | 94.98 | FAIL | limit exceeded | STOMP CONNECT, STOMP SEND echo | 520/0 |

## Stage R5-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 455 | 109 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 305 | 113 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 52 | 70 | 0.00 | 0 | PASS |
| GET /users/me/parties | 442 | 53 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 265 | 51 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 71 | 60 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 76 | 59 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 76 | 55 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 76 | 57 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 76 | 54 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 19 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 57 | 55 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 34 | 139 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 6 | 61 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 6 | 70 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 38 | 58 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 38 | 57 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 38 | 44 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 38 | 83 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 71 | 81 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 57 | 57 | 8.7 |
| app-open | 180 | 180 | 27.5 |
| apply | 34 | 34 | 5.2 |
| chat | 38 | 38 | 5.8 |
| create-party-post | 6 | 6 | 0.9 |
| host-alerts-approve | 19 | 19 | 2.9 |
| lounge-scroll | 89 | 89 | 13.6 |
| my-page | 6 | 6 | 0.9 |
| post-detail | 175 | 175 | 26.8 |
| profile | 50 | 50 | 7.6 |

## Stage R5-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 915 | 107 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 584 | 112 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 128 | 71 | 0.00 | 0 | PASS |
| GET /users/me/parties | 889 | 54 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 566 | 53 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 76 | 46 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 43 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 125 | 57 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 125 | 50 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 125 | 56 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 125 | 57 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 30 | 41 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 95 | 58 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 45 | 136 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 7 | 78 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 7 | 73 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 81 | 63 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 81 | 53 | 0.00 | 0 | PASS |
| WS open /ws-chat | 81 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 81 | 85 | 0.00 | 0 | PASS |
| STOMP SEND echo | 160 | 94 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 95 | 95 | 7.2 |
| app-open | 360 | 360 | 27.1 |
| apply | 45 | 45 | 3.4 |
| chat | 81 | 81 | 6.1 |
| create-party-post | 7 | 7 | 0.5 |
| host-alerts-approve | 30 | 30 | 2.3 |
| lounge-scroll | 188 | 188 | 14.2 |
| my-page | 20 | 20 | 1.5 |
| post-detail | 384 | 384 | 28.9 |
| profile | 117 | 117 | 8.8 |

## Stage R5-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1147 | 108 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 759 | 116 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 139 | 81 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1077 | 53 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 699 | 52 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 61 | 54 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 52 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 166 | 53 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 166 | 50 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 166 | 55 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 166 | 49 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 42 | 43 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 124 | 56 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 72 | 130 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 182 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 9 | 59 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 9 | 73 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 84 | 79 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 84 | 56 | 0.00 | 0 | PASS |
| WS open /ws-chat | 84 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 84 | 81 | 0.00 | 0 | PASS |
| STOMP SEND echo | 162 | 106 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 124 | 124 | 7.5 |
| app-open | 450 | 450 | 27.3 |
| apply | 72 | 72 | 4.4 |
| chat | 84 | 84 | 5.1 |
| create-party-post | 9 | 9 | 0.5 |
| host-alerts-approve | 42 | 42 | 2.6 |
| lounge-scroll | 238 | 238 | 14.5 |
| my-page | 23 | 23 | 1.4 |
| post-detail | 476 | 476 | 28.9 |
| profile | 128 | 128 | 7.8 |

## Stage R5-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1350 | 110 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 913 | 124 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 165 | 78 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1355 | 54 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 791 | 55 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 60 | 47 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 38 | 61 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 226 | 56 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 226 | 51 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 226 | 57 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 226 | 53 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 60 | 39 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 166 | 52 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 76 | 159 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 185 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 23 | 66 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 23 | 70 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 126 | 80 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 126 | 61 | 0.00 | 0 | PASS |
| WS open /ws-chat | 126 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 126 | 91 | 0.00 | 0 | PASS |
| STOMP SEND echo | 247 | 114 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 166 | 166 | 8.5 |
| app-open | 540 | 540 | 27.6 |
| apply | 76 | 76 | 3.9 |
| chat | 126 | 126 | 6.5 |
| create-party-post | 23 | 23 | 1.2 |
| host-alerts-approve | 60 | 60 | 3.1 |
| lounge-scroll | 247 | 247 | 12.6 |
| my-page | 34 | 34 | 1.7 |
| post-detail | 531 | 531 | 27.2 |
| profile | 150 | 150 | 7.7 |

## Stage R5-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1605 | 112 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1037 | 133 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 194 | 83 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1537 | 56 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 947 | 60 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 60 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 37 | 47 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 228 | 58 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 228 | 57 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 228 | 59 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 228 | 58 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 52 | 58 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 176 | 60 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 106 | 170 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 173 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 19 | 67 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 19 | 80 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 129 | 93 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 129 | 63 | 0.00 | 0 | PASS |
| WS open /ws-chat | 129 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 129 | 95 | 0.00 | 0 | PASS |
| STOMP SEND echo | 245 | 108 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 176 | 176 | 7.7 |
| app-open | 630 | 630 | 27.6 |
| apply | 106 | 106 | 4.7 |
| chat | 129 | 129 | 5.7 |
| create-party-post | 19 | 19 | 0.8 |
| host-alerts-approve | 52 | 52 | 2.3 |
| lounge-scroll | 326 | 326 | 14.3 |
| my-page | 36 | 36 | 1.6 |
| post-detail | 629 | 629 | 27.6 |
| profile | 176 | 176 | 7.7 |

## Stage R5-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1837 | 120 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1211 | 154 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 222 | 94 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1731 | 69 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1083 | 74 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 68 | 104 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 47 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 277 | 65 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 277 | 59 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 277 | 67 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 277 | 61 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 82 | 57 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 195 | 117 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 107 | 177 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 186 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 19 | 264 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 19 | 301 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 136 | 92 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 136 | 91 | 0.00 | 0 | PASS |
| WS open /ws-chat | 136 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 136 | 109 | 0.00 | 0 | PASS |
| STOMP SEND echo | 242 | 131 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 195 | 195 | 7.5 |
| app-open | 720 | 720 | 27.6 |
| apply | 107 | 107 | 4.1 |
| chat | 136 | 136 | 5.2 |
| create-party-post | 19 | 19 | 0.7 |
| host-alerts-approve | 82 | 82 | 3.1 |
| lounge-scroll | 378 | 378 | 14.5 |
| my-page | 31 | 31 | 1.2 |
| post-detail | 734 | 734 | 28.1 |
| profile | 211 | 211 | 8.1 |

## Stage R5-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2282 | 190 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1498 | 241 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 302 | 119 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2189 | 107 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1385 | 99 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 66 | 229 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 33 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 323 | 108 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 323 | 106 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 323 | 112 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 323 | 110 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 85 | 116 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 238 | 84 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 150 | 276 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 417 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 23 | 88 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 23 | 118 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 183 | 191 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 183 | 121 | 0.00 | 0 | PASS |
| WS open /ws-chat | 183 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 183 | 278 | 0.00 | 0 | PASS |
| STOMP SEND echo | 354 | 313 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 238 | 238 | 7.3 |
| app-open | 900 | 900 | 27.5 |
| apply | 150 | 150 | 4.6 |
| chat | 183 | 183 | 5.6 |
| create-party-post | 23 | 23 | 0.7 |
| host-alerts-approve | 85 | 85 | 2.6 |
| lounge-scroll | 459 | 459 | 14.0 |
| my-page | 50 | 50 | 1.5 |
| post-detail | 909 | 909 | 27.8 |
| profile | 276 | 276 | 8.4 |

## Stage R5-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2744 | 181 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1915 | 239 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 383 | 172 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2593 | 99 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1751 | 103 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 66 | 208 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 26 | 49 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 435 | 97 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 435 | 98 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 435 | 108 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 435 | 102 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 113 | 87 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 322 | 87 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 147 | 279 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 4 | 503 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 39 | 138 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 39 | 126 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 197 | 128 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 197 | 108 | 0.00 | 0 | PASS |
| WS open /ws-chat | 197 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 197 | 211 | 0.00 | 0 | PASS |
| STOMP SEND echo | 368 | 263 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 322 | 322 | 8.0 |
| app-open | 1080 | 1080 | 26.7 |
| apply | 147 | 147 | 3.6 |
| chat | 197 | 197 | 4.9 |
| create-party-post | 39 | 39 | 1.0 |
| host-alerts-approve | 113 | 113 | 2.8 |
| lounge-scroll | 545 | 545 | 13.5 |
| my-page | 53 | 53 | 1.3 |
| post-detail | 1195 | 1195 | 29.5 |
| profile | 356 | 356 | 8.8 |

## Stage R5-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3601 | 461 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2395 | 609 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 468 | 375 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3522 | 263 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2209 | 269 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 67 | 314 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 30 | 125 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 547 | 283 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 547 | 230 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 547 | 300 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 547 | 282 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 139 | 290 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 408 | 283 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 212 | 764 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 799 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 38 | 420 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 38 | 436 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 302 | 380 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 302 | 330 | 0.00 | 0 | PASS |
| WS open /ws-chat | 302 | 131 | 0.00 | 0 | PASS |
| STOMP CONNECT | 302 | 3066 | 0.00 | 0 | FAIL |
| STOMP SEND echo | 571 | 2887 | 0.00 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 408 | 408 | 7.8 |
| app-open | 1440 | 1440 | 27.6 |
| apply | 212 | 212 | 4.1 |
| chat | 302 | 302 | 5.8 |
| create-party-post | 38 | 38 | 0.7 |
| host-alerts-approve | 139 | 139 | 2.7 |
| lounge-scroll | 683 | 683 | 13.1 |
| my-page | 76 | 76 | 1.5 |
| post-detail | 1492 | 1492 | 28.6 |
| profile | 429 | 429 | 8.2 |

