# Load test repetition R1

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R1-1 | 1 | 3.42 | 12.12 | PASS | all judged APIs within limits | - | 537/0 |
| R1-2 | 2 | 7.53 | 24.70 | PASS | all judged APIs within limits | - | 519/0 |
| R1-2.5 | 2.5 | 9.08 | 30.06 | PASS | all judged APIs within limits | - | 504/0 |
| R1-3 | 3 | 10.97 | 35.94 | PASS | all judged APIs within limits | - | 511/0 |
| R1-3.5 | 3.5 | 13.33 | 42.93 | PASS | all judged APIs within limits | - | 561/0 |
| R1-4 | 4 | 14.51 | 47.34 | PASS | all judged APIs within limits | - | 576/0 |
| R1-5 | 5 | 18.57 | 60.92 | PASS | all judged APIs within limits | - | 563/0 |
| R1-6 | 6 | 21.52 | 70.77 | PASS | all judged APIs within limits | - | 600/11 |
| R1-8 | 8 | 29.42 | 95.81 | PASS | all judged APIs within limits | - | 567/0 |
| R1-10 | 10 | 33.69 | 113.89 | FAIL | limit exceeded | STOMP CONNECT, POST /parties/{uuid}/join-requests, GET /posts/{uuid}, POST /notification-center/received-applications/read, GET /posts, GET /notification-center/notices, POST /chat/rooms/{uuid}/read, GET /users/me/parties, GET /notification-center/sent-applications, POST /notification-center/sent-applications/read, POST /notification-center/notices/read, GET /posts/author/{uuid}, GET /chat/rooms/{uuid}/messages, GET /users/{uuid}/basic-info, GET /notification-center/received-applications, STOMP SEND echo, WS open /ws-chat | 491/0 |

## Stage R1-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 451 | 185 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 261 | 176 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 41 | 131 | 0.00 | 0 | INSUFFICIENT |
| GET /users/me/parties | 455 | 122 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 231 | 113 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 71 | 291 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 100 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 68 | 134 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 68 | 99 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 68 | 99 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 68 | 126 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 25 | 123 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 43 | 132 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests | 20 | 225 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 5 | 145 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 5 | 70 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 45 | 77 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 45 | 126 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 45 | 48 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 45 | 151 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 87 | 154 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 43 | 43 | 7.0 |
| app-open | 180 | 180 | 29.3 |
| apply | 20 | 20 | 3.3 |
| chat | 45 | 45 | 7.3 |
| create-party-post | 5 | 5 | 0.8 |
| host-alerts-approve | 25 | 25 | 4.1 |
| lounge-scroll | 86 | 86 | 14.0 |
| my-page | 4 | 4 | 0.7 |
| post-detail | 167 | 167 | 27.2 |
| profile | 40 | 40 | 6.5 |

## Stage R1-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 905 | 179 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 649 | 175 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 134 | 119 | 0.00 | 0 | PASS |
| GET /users/me/parties | 846 | 115 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 593 | 121 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 76 | 104 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 31 | 106 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 156 | 128 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 156 | 111 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 156 | 123 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 156 | 106 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 32 | 120 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 124 | 123 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 61 | 180 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 2 | 54 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 2 | 63 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 62 | 110 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 62 | 120 | 0.00 | 0 | PASS |
| WS open /ws-chat | 62 | 51 | 0.00 | 0 | PASS |
| STOMP CONNECT | 62 | 137 | 0.00 | 0 | PASS |
| STOMP SEND echo | 119 | 140 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 124 | 124 | 9.1 |
| app-open | 360 | 360 | 26.5 |
| apply | 61 | 61 | 4.5 |
| chat | 62 | 62 | 4.6 |
| create-party-post | 2 | 2 | 0.1 |
| host-alerts-approve | 32 | 32 | 2.4 |
| lounge-scroll | 183 | 183 | 13.5 |
| my-page | 17 | 17 | 1.3 |
| post-detail | 392 | 392 | 28.9 |
| profile | 123 | 123 | 9.1 |

## Stage R1-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1141 | 177 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 766 | 178 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 146 | 137 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1090 | 113 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 685 | 118 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 102 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 44 | 72 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 169 | 132 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 169 | 110 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 169 | 122 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 169 | 80 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 37 | 114 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 132 | 124 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 73 | 194 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 10 | 153 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 10 | 128 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 90 | 116 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 90 | 109 | 0.00 | 0 | PASS |
| WS open /ws-chat | 90 | 131 | 0.00 | 0 | PASS |
| STOMP CONNECT | 90 | 139 | 0.00 | 0 | PASS |
| STOMP SEND echo | 170 | 145 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 132 | 132 | 8.1 |
| app-open | 450 | 450 | 27.5 |
| apply | 73 | 73 | 4.5 |
| chat | 90 | 90 | 5.5 |
| create-party-post | 10 | 10 | 0.6 |
| host-alerts-approve | 37 | 37 | 2.3 |
| lounge-scroll | 231 | 231 | 14.1 |
| my-page | 22 | 22 | 1.3 |
| post-detail | 458 | 458 | 28.0 |
| profile | 132 | 132 | 8.1 |

## Stage R1-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1370 | 183 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 937 | 186 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 184 | 148 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1296 | 127 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 840 | 123 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 109 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 36 | 78 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 204 | 120 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 204 | 113 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 204 | 109 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 204 | 109 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 56 | 117 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 148 | 132 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 89 | 220 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 16 | 284 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 16 | 175 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 100 | 126 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 100 | 128 | 0.00 | 0 | PASS |
| WS open /ws-chat | 100 | 127 | 0.00 | 0 | PASS |
| STOMP CONNECT | 100 | 97 | 0.00 | 0 | PASS |
| STOMP SEND echo | 195 | 149 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 148 | 148 | 7.5 |
| app-open | 540 | 540 | 27.4 |
| apply | 89 | 89 | 4.5 |
| chat | 100 | 100 | 5.1 |
| create-party-post | 16 | 16 | 0.8 |
| host-alerts-approve | 56 | 56 | 2.8 |
| lounge-scroll | 274 | 274 | 13.9 |
| my-page | 32 | 32 | 1.6 |
| post-detail | 554 | 554 | 28.1 |
| profile | 165 | 165 | 8.4 |

## Stage R1-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1613 | 111 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1127 | 126 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 229 | 82 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1515 | 55 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1045 | 58 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 152 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 51 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 253 | 54 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 253 | 50 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 253 | 61 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 253 | 61 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 67 | 66 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 186 | 53 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 82 | 152 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 177 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 19 | 71 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 19 | 81 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 118 | 76 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 118 | 66 | 0.00 | 0 | PASS |
| WS open /ws-chat | 118 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 118 | 87 | 0.00 | 0 | PASS |
| STOMP SEND echo | 232 | 85 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 186 | 186 | 7.8 |
| app-open | 630 | 630 | 26.3 |
| apply | 82 | 82 | 3.4 |
| chat | 118 | 118 | 4.9 |
| create-party-post | 19 | 19 | 0.8 |
| host-alerts-approve | 67 | 67 | 2.8 |
| lounge-scroll | 334 | 334 | 13.9 |
| my-page | 45 | 45 | 1.9 |
| post-detail | 708 | 708 | 29.5 |
| profile | 210 | 210 | 8.8 |

## Stage R1-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1825 | 112 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1191 | 135 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 212 | 82 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1768 | 57 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1097 | 65 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 108 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 47 | 46 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 254 | 61 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 254 | 68 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 254 | 60 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 254 | 64 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 68 | 53 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 186 | 50 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 105 | 138 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 18 | 73 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 18 | 94 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 155 | 88 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 155 | 74 | 0.00 | 0 | PASS |
| WS open /ws-chat | 155 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 155 | 89 | 0.00 | 0 | PASS |
| STOMP SEND echo | 277 | 97 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 186 | 186 | 7.1 |
| app-open | 720 | 720 | 27.6 |
| apply | 105 | 105 | 4.0 |
| chat | 155 | 155 | 5.9 |
| create-party-post | 18 | 18 | 0.7 |
| host-alerts-approve | 68 | 68 | 2.6 |
| lounge-scroll | 367 | 367 | 14.1 |
| my-page | 33 | 33 | 1.3 |
| post-detail | 757 | 757 | 29.0 |
| profile | 202 | 202 | 7.7 |

## Stage R1-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2278 | 135 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1556 | 181 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 317 | 111 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2185 | 80 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1415 | 86 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 71 | 237 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 40 | 48 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 367 | 78 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 367 | 82 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 367 | 94 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 367 | 88 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 93 | 78 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 274 | 77 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 132 | 199 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 3 | 312 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 21 | 69 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 21 | 83 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 182 | 89 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 182 | 85 | 0.00 | 0 | PASS |
| WS open /ws-chat | 182 | 46 | 0.00 | 0 | PASS |
| STOMP CONNECT | 182 | 120 | 0.00 | 0 | PASS |
| STOMP SEND echo | 364 | 116 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 274 | 274 | 8.2 |
| app-open | 900 | 900 | 26.9 |
| apply | 132 | 132 | 3.9 |
| chat | 182 | 182 | 5.4 |
| create-party-post | 21 | 21 | 0.6 |
| host-alerts-approve | 93 | 93 | 2.8 |
| lounge-scroll | 457 | 457 | 13.7 |
| my-page | 46 | 46 | 1.4 |
| post-detail | 947 | 947 | 28.3 |
| profile | 290 | 290 | 8.7 |

## Stage R1-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2715 | 181 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1789 | 233 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 334 | 161 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2626 | 99 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1618 | 100 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 76 | 198 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 37 | 52 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 405 | 101 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 405 | 101 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 405 | 110 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 405 | 101 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 104 | 114 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 301 | 93 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 182 | 271 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 36 | 119 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 36 | 195 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 215 | 126 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 215 | 104 | 0.00 | 0 | PASS |
| WS open /ws-chat | 215 | 48 | 0.00 | 0 | PASS |
| STOMP CONNECT | 215 | 158 | 0.00 | 0 | PASS |
| STOMP SEND echo | 405 | 176 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 301 | 301 | 7.8 |
| app-open | 1080 | 1080 | 27.9 |
| apply | 182 | 182 | 4.7 |
| chat | 215 | 215 | 5.6 |
| create-party-post | 36 | 36 | 0.9 |
| host-alerts-approve | 104 | 104 | 2.7 |
| lounge-scroll | 519 | 519 | 13.4 |
| my-page | 54 | 54 | 1.4 |
| post-detail | 1073 | 1073 | 27.7 |
| profile | 309 | 309 | 8.0 |

## Stage R1-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3614 | 430 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2468 | 609 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 509 | 399 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3479 | 218 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2283 | 219 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 73 | 293 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 39 | 137 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 557 | 259 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 557 | 217 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 557 | 295 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 557 | 274 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 140 | 296 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 417 | 225 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 239 | 735 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 10 | 1200 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 33 | 304 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 33 | 384 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 282 | 401 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 282 | 317 | 0.00 | 0 | PASS |
| WS open /ws-chat | 282 | 47 | 0.00 | 0 | PASS |
| STOMP CONNECT | 282 | 360 | 0.00 | 0 | PASS |
| STOMP SEND echo | 553 | 402 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 417 | 417 | 7.9 |
| app-open | 1441 | 1441 | 27.2 |
| apply | 239 | 239 | 4.5 |
| chat | 282 | 282 | 5.3 |
| create-party-post | 33 | 33 | 0.6 |
| host-alerts-approve | 140 | 140 | 2.6 |
| lounge-scroll | 699 | 699 | 13.2 |
| my-page | 82 | 82 | 1.5 |
| post-detail | 1497 | 1497 | 28.3 |
| profile | 465 | 465 | 8.8 |

## Stage R1-10

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 5217 | 4903 | 0.02 | 0 | FAIL |
| GET /posts/{uuid} | 2704 | 5124 | 0.00 | 0 | FAIL |
| GET /posts/author/{uuid} | 553 | 4199 | 0.00 | 0 | FAIL |
| GET /users/me/parties | 4305 | 4417 | 0.00 | 0 | FAIL |
| GET /users/{uuid}/basic-info | 2526 | 4135 | 0.00 | 0 | FAIL |
| POST /posts/img/thumbnail/par/download | 55 | 563 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 26 | 1093 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 587 | 4824 | 0.00 | 0 | FAIL |
| GET /notification-center/received-applications | 587 | 4135 | 0.17 | 0 | FAIL |
| GET /notification-center/sent-applications | 587 | 4416 | 0.00 | 0 | FAIL |
| POST /notification-center/notices/read | 587 | 4222 | 0.17 | 0 | FAIL |
| POST /notification-center/received-applications/read | 160 | 4953 | 0.00 | 0 | FAIL |
| POST /notification-center/sent-applications/read | 427 | 4400 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests | 245 | 6071 | 0.00 | 0 | FAIL |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 10 | 7493 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 37 | 5004 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 37 | 4780 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 334 | 4199 | 0.00 | 0 | FAIL |
| POST /chat/rooms/{uuid}/read | 300 | 4694 | 0.00 | 0 | FAIL |
| WS open /ws-chat | 334 | 2208 | 0.00 | 0 | FAIL |
| STOMP CONNECT | 334 | 4302 | 10.18 | 0 | FAIL |
| STOMP SEND echo | 549 | 3382 | 0.36 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 427 | 425 | 7.0 |
| app-open | 1800 | 1799 | 29.5 |
| apply | 245 | 245 | 4.0 |
| chat | 334 | 298 | 5.5 |
| create-party-post | 37 | 37 | 0.6 |
| host-alerts-approve | 160 | 160 | 2.6 |
| lounge-scroll | 820 | 820 | 13.4 |
| my-page | 84 | 84 | 1.4 |
| post-detail | 1681 | 1681 | 27.5 |
| profile | 516 | 516 | 8.5 |

