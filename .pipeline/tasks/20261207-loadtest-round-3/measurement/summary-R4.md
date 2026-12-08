# Load test repetition R4

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R4-1 | 1 | 4.06 | 13.23 | PASS | all judged APIs within limits | - | 600/6 |
| R4-2 | 2 | 7.54 | 24.59 | PASS | all judged APIs within limits | - | 586/0 |
| R4-2.5 | 2.5 | 8.92 | 29.43 | PASS | all judged APIs within limits | - | 501/0 |
| R4-3 | 3 | 10.47 | 35.42 | PASS | all judged APIs within limits | - | 425/0 |
| R4-3.5 | 3.5 | 12.66 | 41.92 | PASS | all judged APIs within limits | - | 563/0 |
| R4-4 | 4 | 14.79 | 48.69 | PASS | all judged APIs within limits | - | 591/0 |
| R4-5 | 5 | 18.18 | 59.41 | PASS | all judged APIs within limits | - | 472/0 |
| R4-6 | 6 | 21.42 | 70.93 | PASS | all judged APIs within limits | - | 489/0 |
| R4-8 | 8 | 29.38 | 96.02 | FAIL | limit exceeded | STOMP SEND echo, STOMP CONNECT | 479/0 |

## Stage R4-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 478 | 181 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 344 | 183 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 68 | 144 | 0.00 | 0 | PASS |
| GET /users/me/parties | 426 | 118 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 322 | 111 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 83 | 100 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 48 | 123 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 79 | 126 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 79 | 61 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 79 | 129 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 79 | 116 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 11 | 101 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 68 | 120 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 25 | 211 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 4 | 139 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 4 | 65 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 31 | 113 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 31 | 49 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 31 | 123 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 31 | 154 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 60 | 155 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 68 | 68 | 9.3 |
| app-open | 180 | 180 | 24.7 |
| apply | 25 | 25 | 3.4 |
| chat | 31 | 31 | 4.2 |
| create-party-post | 4 | 4 | 0.5 |
| host-alerts-approve | 11 | 11 | 1.5 |
| lounge-scroll | 114 | 114 | 15.6 |
| my-page | 7 | 7 | 1.0 |
| post-detail | 226 | 226 | 31.0 |
| profile | 64 | 64 | 8.8 |

## Stage R4-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 929 | 194 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 606 | 185 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 126 | 140 | 0.00 | 0 | PASS |
| GET /users/me/parties | 871 | 126 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 574 | 129 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 79 | 53 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 36 | 77 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 143 | 134 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 143 | 105 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 143 | 120 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 143 | 125 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 33 | 112 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 110 | 119 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 51 | 204 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 7 | 154 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 7 | 135 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 72 | 130 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 72 | 131 | 0.00 | 0 | PASS |
| WS open /ws-chat | 72 | 146 | 0.00 | 0 | PASS |
| STOMP CONNECT | 72 | 170 | 0.00 | 0 | PASS |
| STOMP SEND echo | 137 | 155 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 110 | 110 | 8.1 |
| app-open | 360 | 360 | 26.5 |
| apply | 51 | 51 | 3.8 |
| chat | 72 | 72 | 5.3 |
| create-party-post | 7 | 7 | 0.5 |
| host-alerts-approve | 33 | 33 | 2.4 |
| lounge-scroll | 202 | 202 | 14.9 |
| my-page | 24 | 24 | 1.8 |
| post-detail | 384 | 384 | 28.3 |
| profile | 115 | 115 | 8.5 |

## Stage R4-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1134 | 202 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 734 | 196 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 134 | 150 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1102 | 127 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 674 | 127 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 138 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 30 | 108 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 152 | 134 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 152 | 123 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 152 | 114 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 152 | 116 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 44 | 117 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 108 | 134 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 69 | 266 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 10 | 123 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 10 | 142 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 96 | 142 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 96 | 135 | 0.00 | 0 | PASS |
| WS open /ws-chat | 96 | 134 | 0.00 | 0 | PASS |
| STOMP CONNECT | 96 | 168 | 0.00 | 0 | PASS |
| STOMP SEND echo | 187 | 164 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 108 | 108 | 6.7 |
| app-open | 450 | 450 | 28.0 |
| apply | 69 | 69 | 4.3 |
| chat | 96 | 96 | 6.0 |
| create-party-post | 10 | 10 | 0.6 |
| host-alerts-approve | 44 | 44 | 2.7 |
| lounge-scroll | 224 | 224 | 13.9 |
| my-page | 23 | 23 | 1.4 |
| post-detail | 461 | 461 | 28.7 |
| profile | 121 | 121 | 7.5 |

## Stage R4-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1344 | 187 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 887 | 183 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 160 | 114 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1324 | 118 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 760 | 125 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 63 | 119 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 26 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 207 | 134 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 207 | 118 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 207 | 131 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 207 | 126 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 62 | 114 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 145 | 122 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 82 | 204 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 182 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 16 | 144 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 16 | 124 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 114 | 127 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 114 | 115 | 0.00 | 0 | PASS |
| WS open /ws-chat | 114 | 132 | 0.00 | 0 | PASS |
| STOMP CONNECT | 114 | 153 | 0.00 | 0 | PASS |
| STOMP SEND echo | 203 | 175 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 145 | 145 | 7.7 |
| app-open | 540 | 540 | 28.6 |
| apply | 82 | 82 | 4.4 |
| chat | 114 | 114 | 6.0 |
| create-party-post | 16 | 16 | 0.8 |
| host-alerts-approve | 62 | 62 | 3.3 |
| lounge-scroll | 248 | 248 | 13.2 |
| my-page | 30 | 30 | 1.6 |
| post-detail | 506 | 506 | 26.8 |
| profile | 142 | 142 | 7.5 |

## Stage R4-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1588 | 111 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1044 | 128 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 208 | 76 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1542 | 55 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 952 | 57 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 69 | 65 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 44 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 237 | 56 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 237 | 55 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 237 | 65 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 237 | 58 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 58 | 66 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 179 | 52 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 102 | 154 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 5 | 282 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 18 | 69 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 18 | 89 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 132 | 77 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 132 | 68 | 0.00 | 0 | PASS |
| WS open /ws-chat | 132 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 132 | 102 | 0.00 | 0 | PASS |
| STOMP SEND echo | 252 | 109 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 179 | 179 | 7.9 |
| app-open | 630 | 630 | 27.6 |
| apply | 102 | 102 | 4.5 |
| chat | 132 | 132 | 5.8 |
| create-party-post | 18 | 18 | 0.8 |
| host-alerts-approve | 58 | 58 | 2.5 |
| lounge-scroll | 310 | 310 | 13.6 |
| my-page | 36 | 36 | 1.6 |
| post-detail | 620 | 620 | 27.2 |
| profile | 194 | 194 | 8.5 |

## Stage R4-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1810 | 114 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1244 | 136 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 264 | 95 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1754 | 61 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1151 | 67 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 90 | 65 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 42 | 45 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 278 | 64 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 278 | 56 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 278 | 65 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 278 | 64 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 76 | 66 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 202 | 58 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 109 | 172 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 503 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 26 | 93 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 26 | 88 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 144 | 82 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 144 | 74 | 0.00 | 0 | PASS |
| WS open /ws-chat | 144 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 144 | 92 | 0.00 | 0 | PASS |
| STOMP SEND echo | 281 | 131 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 202 | 202 | 7.6 |
| app-open | 720 | 720 | 27.0 |
| apply | 109 | 109 | 4.1 |
| chat | 144 | 144 | 5.4 |
| create-party-post | 26 | 26 | 1.0 |
| host-alerts-approve | 76 | 76 | 2.9 |
| lounge-scroll | 344 | 344 | 12.9 |
| my-page | 41 | 41 | 1.5 |
| post-detail | 756 | 756 | 28.4 |
| profile | 245 | 245 | 9.2 |

## Stage R4-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2287 | 136 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1480 | 183 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 292 | 106 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2207 | 81 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1366 | 84 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 68 | 227 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 52 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 327 | 74 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 327 | 82 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 327 | 88 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 327 | 87 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 77 | 67 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 250 | 71 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 134 | 186 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 303 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 23 | 115 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 23 | 137 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 192 | 104 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 192 | 86 | 0.00 | 0 | PASS |
| WS open /ws-chat | 192 | 49 | 0.00 | 0 | PASS |
| STOMP CONNECT | 192 | 115 | 0.00 | 0 | PASS |
| STOMP SEND echo | 375 | 162 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 250 | 250 | 7.6 |
| app-open | 900 | 900 | 27.5 |
| apply | 134 | 134 | 4.1 |
| chat | 192 | 192 | 5.9 |
| create-party-post | 23 | 23 | 0.7 |
| host-alerts-approve | 77 | 77 | 2.4 |
| lounge-scroll | 464 | 464 | 14.2 |
| my-page | 51 | 51 | 1.6 |
| post-detail | 917 | 917 | 28.0 |
| profile | 264 | 264 | 8.1 |

## Stage R4-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2687 | 187 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1806 | 266 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 329 | 172 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2642 | 101 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1618 | 103 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 58 | 239 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 23 | 55 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 407 | 103 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 407 | 99 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 407 | 110 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 407 | 103 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 108 | 86 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 299 | 92 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 174 | 285 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 225 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 36 | 121 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 36 | 198 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 223 | 120 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 223 | 107 | 0.00 | 0 | PASS |
| WS open /ws-chat | 223 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 223 | 180 | 0.00 | 0 | PASS |
| STOMP SEND echo | 431 | 283 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 299 | 299 | 7.8 |
| app-open | 1080 | 1080 | 28.0 |
| apply | 174 | 174 | 4.5 |
| chat | 223 | 223 | 5.8 |
| create-party-post | 36 | 36 | 0.9 |
| host-alerts-approve | 108 | 108 | 2.8 |
| lounge-scroll | 491 | 491 | 12.7 |
| my-page | 38 | 38 | 1.0 |
| post-detail | 1097 | 1097 | 28.5 |
| profile | 309 | 309 | 8.0 |

## Stage R4-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3596 | 428 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2480 | 610 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 510 | 390 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3511 | 217 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2296 | 218 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 69 | 276 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 31 | 56 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 549 | 263 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 549 | 216 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 549 | 292 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 549 | 224 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 121 | 222 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 428 | 216 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 226 | 787 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 6 | 888 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 41 | 303 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 41 | 340 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 295 | 410 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 292 | 297 | 0.00 | 0 | PASS |
| WS open /ws-chat | 295 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 295 | 3245 | 1.02 | 0 | FAIL |
| STOMP SEND echo | 554 | 3527 | 0.90 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 428 | 428 | 8.1 |
| app-open | 1440 | 1440 | 27.2 |
| apply | 226 | 226 | 4.3 |
| chat | 295 | 287 | 5.6 |
| create-party-post | 41 | 41 | 0.8 |
| host-alerts-approve | 121 | 121 | 2.3 |
| lounge-scroll | 675 | 675 | 12.7 |
| my-page | 74 | 74 | 1.4 |
| post-detail | 1526 | 1526 | 28.8 |
| profile | 470 | 470 | 8.9 |

