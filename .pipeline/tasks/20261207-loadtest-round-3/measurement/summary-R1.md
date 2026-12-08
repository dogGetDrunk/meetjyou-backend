# Load test repetition R1

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R1-1 | 1 | 3.71 | 12.34 | PASS | all judged APIs within limits | - | 447/0 |
| R1-2 | 2 | 7.04 | 23.52 | PASS | all judged APIs within limits | - | 471/0 |
| R1-2.5 | 2.5 | 9.14 | 29.92 | PASS | all judged APIs within limits | - | 576/0 |
| R1-3 | 3 | 11.07 | 37.06 | PASS | all judged APIs within limits | - | 523/0 |
| R1-3.5 | 3.5 | 12.94 | 42.59 | PASS | all judged APIs within limits | - | 547/0 |
| R1-4 | 4 | 14.58 | 47.88 | PASS | all judged APIs within limits | - | 493/0 |
| R1-5 | 5 | 18.02 | 59.06 | PASS | all judged APIs within limits | - | 439/0 |
| R1-6 | 6 | 22.38 | 72.17 | PASS | all judged APIs within limits | - | 532/0 |
| R1-8 | 8 | 29.20 | 96.22 | FAIL | limit exceeded | STOMP SEND echo, STOMP CONNECT | 476/0 |

## Stage R1-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 446 | 183 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 313 | 184 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 69 | 145 | 0.00 | 0 | PASS |
| GET /users/me/parties | 422 | 116 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 300 | 123 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 62 | 275 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 25 | 111 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 74 | 135 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 74 | 96 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 74 | 101 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 74 | 114 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 17 | 377 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 57 | 134 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 35 | 193 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 6 | 73 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 6 | 84 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 28 | 105 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 28 | 50 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 28 | 89 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 28 | 147 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 56 | 154 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 57 | 57 | 8.5 |
| app-open | 180 | 180 | 26.9 |
| apply | 35 | 35 | 5.2 |
| chat | 28 | 28 | 4.2 |
| create-party-post | 6 | 6 | 0.9 |
| host-alerts-approve | 17 | 17 | 2.5 |
| lounge-scroll | 80 | 80 | 12.0 |
| my-page | 10 | 10 | 1.5 |
| post-detail | 191 | 191 | 28.6 |
| profile | 64 | 64 | 9.6 |

## Stage R1-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 908 | 181 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 564 | 184 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 94 | 153 | 0.00 | 0 | PASS |
| GET /users/me/parties | 897 | 116 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 518 | 121 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 62 | 102 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 28 | 141 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 116 | 129 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 116 | 122 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 116 | 107 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 116 | 123 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 24 | 104 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 92 | 127 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 56 | 193 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 7 | 135 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 7 | 164 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 85 | 94 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 85 | 118 | 0.00 | 0 | PASS |
| WS open /ws-chat | 85 | 132 | 0.00 | 0 | PASS |
| STOMP CONNECT | 85 | 131 | 0.00 | 0 | PASS |
| STOMP SEND echo | 172 | 156 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 92 | 92 | 7.3 |
| app-open | 360 | 360 | 28.4 |
| apply | 56 | 56 | 4.4 |
| chat | 85 | 85 | 6.7 |
| create-party-post | 7 | 7 | 0.6 |
| host-alerts-approve | 24 | 24 | 1.9 |
| lounge-scroll | 181 | 181 | 14.3 |
| my-page | 12 | 12 | 0.9 |
| post-detail | 362 | 362 | 28.6 |
| profile | 88 | 88 | 6.9 |

## Stage R1-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1140 | 188 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 777 | 192 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 140 | 149 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1078 | 124 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 703 | 126 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 82 | 109 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 43 | 126 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 164 | 131 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 164 | 126 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 164 | 109 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 164 | 118 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 34 | 118 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 130 | 131 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 66 | 249 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 6 | 146 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 6 | 140 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 87 | 136 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 87 | 129 | 0.00 | 0 | PASS |
| WS open /ws-chat | 87 | 133 | 0.00 | 0 | PASS |
| STOMP CONNECT | 87 | 146 | 0.00 | 0 | PASS |
| STOMP SEND echo | 176 | 178 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 130 | 130 | 7.9 |
| app-open | 449 | 449 | 27.3 |
| apply | 66 | 66 | 4.0 |
| chat | 87 | 87 | 5.3 |
| create-party-post | 6 | 6 | 0.4 |
| host-alerts-approve | 34 | 34 | 2.1 |
| lounge-scroll | 236 | 236 | 14.3 |
| my-page | 19 | 19 | 1.2 |
| post-detail | 488 | 488 | 29.7 |
| profile | 130 | 130 | 7.9 |

## Stage R1-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1365 | 110 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 970 | 126 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 167 | 81 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1332 | 58 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 827 | 57 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 71 | 110 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 32 | 54 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 223 | 56 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 223 | 52 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 223 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 223 | 52 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 50 | 56 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 173 | 55 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 80 | 156 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 195 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 18 | 111 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 18 | 93 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 117 | 86 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 117 | 70 | 0.00 | 0 | PASS |
| WS open /ws-chat | 117 | 45 | 0.00 | 0 | PASS |
| STOMP CONNECT | 117 | 94 | 0.00 | 0 | PASS |
| STOMP SEND echo | 207 | 122 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 173 | 173 | 8.7 |
| app-open | 540 | 540 | 27.1 |
| apply | 80 | 80 | 4.0 |
| chat | 117 | 117 | 5.9 |
| create-party-post | 18 | 18 | 0.9 |
| host-alerts-approve | 50 | 50 | 2.5 |
| lounge-scroll | 267 | 267 | 13.4 |
| my-page | 30 | 30 | 1.5 |
| post-detail | 565 | 565 | 28.4 |
| profile | 152 | 152 | 7.6 |

## Stage R1-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1583 | 111 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1095 | 134 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 212 | 90 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1543 | 59 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1002 | 62 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 79 | 93 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 38 | 50 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 241 | 58 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 241 | 56 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 241 | 64 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 241 | 58 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 56 | 53 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 185 | 60 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 91 | 278 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 199 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 17 | 78 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 17 | 128 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 133 | 78 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 133 | 62 | 0.00 | 0 | PASS |
| WS open /ws-chat | 133 | 43 | 0.00 | 0 | PASS |
| STOMP CONNECT | 133 | 90 | 0.00 | 0 | PASS |
| STOMP SEND echo | 250 | 127 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 185 | 185 | 7.9 |
| app-open | 630 | 630 | 27.1 |
| apply | 91 | 91 | 3.9 |
| chat | 133 | 133 | 5.7 |
| create-party-post | 17 | 17 | 0.7 |
| host-alerts-approve | 56 | 56 | 2.4 |
| lounge-scroll | 306 | 306 | 13.1 |
| my-page | 36 | 36 | 1.5 |
| post-detail | 675 | 675 | 29.0 |
| profile | 200 | 200 | 8.6 |

## Stage R1-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1796 | 140 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1252 | 165 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 241 | 134 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1736 | 79 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1131 | 83 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 65 | 74 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 44 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 280 | 69 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 280 | 81 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 280 | 81 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 280 | 63 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 65 | 103 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 215 | 77 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 103 | 202 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 2 | 194 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 22 | 82 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 22 | 114 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 137 | 117 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 137 | 103 | 0.00 | 0 | PASS |
| WS open /ws-chat | 137 | 43 | 0.00 | 0 | PASS |
| STOMP CONNECT | 137 | 182 | 0.00 | 0 | PASS |
| STOMP SEND echo | 257 | 137 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 215 | 215 | 8.2 |
| app-open | 720 | 720 | 27.4 |
| apply | 103 | 103 | 3.9 |
| chat | 137 | 137 | 5.2 |
| create-party-post | 22 | 22 | 0.8 |
| host-alerts-approve | 65 | 65 | 2.5 |
| lounge-scroll | 334 | 334 | 12.7 |
| my-page | 46 | 46 | 1.8 |
| post-detail | 765 | 765 | 29.2 |
| profile | 217 | 217 | 8.3 |

## Stage R1-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2258 | 129 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1473 | 177 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 291 | 111 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2215 | 77 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1371 | 83 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 59 | 186 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 30 | 47 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 319 | 77 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 319 | 90 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 319 | 97 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 319 | 83 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 75 | 50 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 244 | 70 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 139 | 182 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 23 | 104 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 23 | 103 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 196 | 98 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 196 | 92 | 0.00 | 0 | PASS |
| WS open /ws-chat | 196 | 44 | 0.00 | 0 | PASS |
| STOMP CONNECT | 196 | 133 | 0.00 | 0 | PASS |
| STOMP SEND echo | 369 | 172 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 244 | 244 | 7.5 |
| app-open | 900 | 900 | 27.7 |
| apply | 139 | 139 | 4.3 |
| chat | 196 | 196 | 6.0 |
| create-party-post | 23 | 23 | 0.7 |
| host-alerts-approve | 75 | 75 | 2.3 |
| lounge-scroll | 435 | 435 | 13.4 |
| my-page | 54 | 54 | 1.7 |
| post-detail | 915 | 915 | 28.2 |
| profile | 263 | 263 | 8.1 |

## Stage R1-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2714 | 189 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1892 | 260 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 399 | 183 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2593 | 101 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1772 | 104 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 68 | 239 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 24 | 52 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 423 | 104 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 423 | 102 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 423 | 110 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 423 | 107 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 100 | 89 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 323 | 94 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 174 | 282 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 33 | 95 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 33 | 154 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 200 | 131 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 200 | 113 | 0.00 | 0 | PASS |
| WS open /ws-chat | 200 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 200 | 170 | 0.00 | 0 | PASS |
| STOMP SEND echo | 373 | 269 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 323 | 323 | 8.0 |
| app-open | 1080 | 1080 | 26.8 |
| apply | 174 | 174 | 4.3 |
| chat | 200 | 200 | 5.0 |
| create-party-post | 33 | 33 | 0.8 |
| host-alerts-approve | 100 | 100 | 2.5 |
| lounge-scroll | 521 | 521 | 12.9 |
| my-page | 62 | 62 | 1.5 |
| post-detail | 1165 | 1165 | 28.9 |
| profile | 371 | 371 | 9.2 |

## Stage R1-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3656 | 466 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2365 | 623 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 518 | 406 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3556 | 264 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2200 | 275 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 61 | 260 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 33 | 91 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 561 | 284 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 561 | 258 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 561 | 296 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 561 | 285 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 139 | 335 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 422 | 260 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 204 | 787 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 6 | 1011 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 48 | 308 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 48 | 401 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 314 | 400 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 304 | 308 | 0.00 | 0 | PASS |
| WS open /ws-chat | 314 | 52 | 0.00 | 0 | PASS |
| STOMP CONNECT | 314 | 3590 | 3.18 | 0 | FAIL |
| STOMP SEND echo | 574 | 3243 | 4.36 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 422 | 422 | 8.0 |
| app-open | 1440 | 1440 | 27.2 |
| apply | 204 | 204 | 3.9 |
| chat | 314 | 279 | 5.9 |
| create-party-post | 48 | 48 | 0.9 |
| host-alerts-approve | 139 | 139 | 2.6 |
| lounge-scroll | 728 | 728 | 13.8 |
| my-page | 69 | 69 | 1.3 |
| post-detail | 1449 | 1449 | 27.4 |
| profile | 478 | 478 | 9.0 |

