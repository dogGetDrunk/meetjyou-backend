# Load test repetition R3

| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |
|---|---|---|---|---|---|---|---|
| R3-1 | 1 | 3.79 | 12.71 | PASS | all judged APIs within limits | - | 541/0 |
| R3-2 | 2 | 6.89 | 24.14 | PASS | all judged APIs within limits | - | 537/0 |
| R3-2.5 | 2.5 | 9.40 | 30.80 | PASS | all judged APIs within limits | - | 517/0 |
| R3-3 | 3 | 11.08 | 35.71 | PASS | all judged APIs within limits | - | 600/71 |
| R3-3.5 | 3.5 | 12.75 | 41.13 | PASS | all judged APIs within limits | - | 600/49 |
| R3-4 | 4 | 14.94 | 47.95 | PASS | all judged APIs within limits | - | 520/0 |
| R3-5 | 5 | 18.39 | 59.92 | PASS | all judged APIs within limits | - | 471/0 |
| R3-6 | 6 | 21.76 | 71.14 | PASS | all judged APIs within limits | - | 443/0 |
| R3-8 | 8 | 28.84 | 94.48 | FAIL | limit exceeded | STOMP CONNECT, STOMP SEND echo | 520/0 |

## Stage R3-1

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 455 | 187 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 298 | 194 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 73 | 125 | 0.00 | 0 | PASS |
| GET /users/me/parties | 445 | 116 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 297 | 126 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 138 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 105 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 70 | 134 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 70 | 106 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 70 | 123 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 70 | 125 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 19 | 129 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 51 | 109 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 18 | 203 | 0.00 | 0 | INSUFFICIENT |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 5 | 111 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 5 | 120 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 40 | 84 | 0.00 | 0 | INSUFFICIENT |
| POST /chat/rooms/{uuid}/read | 40 | 119 | 0.00 | 0 | INSUFFICIENT |
| WS open /ws-chat | 40 | 51 | 0.00 | 0 | INSUFFICIENT |
| STOMP CONNECT | 40 | 145 | 0.00 | 0 | INSUFFICIENT |
| STOMP SEND echo | 72 | 141 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 51 | 51 | 7.5 |
| app-open | 180 | 180 | 26.4 |
| apply | 18 | 18 | 2.6 |
| chat | 40 | 40 | 5.9 |
| create-party-post | 5 | 5 | 0.7 |
| host-alerts-approve | 19 | 19 | 2.8 |
| lounge-scroll | 90 | 90 | 13.2 |
| my-page | 9 | 9 | 1.3 |
| post-detail | 201 | 201 | 29.5 |
| profile | 69 | 69 | 10.1 |

## Stage R3-2

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 898 | 191 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 563 | 201 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 95 | 142 | 0.00 | 0 | PASS |
| GET /users/me/parties | 893 | 119 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 470 | 123 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 129 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 31 | 78 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 153 | 131 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 153 | 104 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 153 | 117 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 153 | 123 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 47 | 113 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 106 | 131 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 56 | 211 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 13 | 115 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 13 | 156 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 80 | 114 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 80 | 121 | 0.00 | 0 | PASS |
| WS open /ws-chat | 80 | 126 | 0.00 | 0 | PASS |
| STOMP CONNECT | 80 | 175 | 0.00 | 0 | PASS |
| STOMP SEND echo | 158 | 158 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 106 | 106 | 8.5 |
| app-open | 360 | 360 | 29.0 |
| apply | 56 | 56 | 4.5 |
| chat | 80 | 80 | 6.4 |
| create-party-post | 13 | 13 | 1.0 |
| host-alerts-approve | 47 | 47 | 3.8 |
| lounge-scroll | 165 | 165 | 13.3 |
| my-page | 16 | 16 | 1.3 |
| post-detail | 313 | 313 | 25.2 |
| profile | 85 | 85 | 6.8 |

## Stage R3-2.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1134 | 177 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 820 | 178 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 169 | 145 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1079 | 115 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 744 | 120 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 66 | 100 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 34 | 98 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 183 | 116 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 183 | 97 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 183 | 121 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 183 | 112 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 47 | 119 | 0.00 | 0 | INSUFFICIENT |
| POST /notification-center/sent-applications/read | 136 | 111 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 79 | 191 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 1 | 169 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 17 | 121 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 17 | 154 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 81 | 91 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 81 | 99 | 0.00 | 0 | PASS |
| WS open /ws-chat | 81 | 127 | 0.00 | 0 | PASS |
| STOMP CONNECT | 81 | 138 | 0.00 | 0 | PASS |
| STOMP SEND echo | 145 | 149 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 136 | 136 | 8.0 |
| app-open | 450 | 450 | 26.6 |
| apply | 79 | 79 | 4.7 |
| chat | 81 | 81 | 4.8 |
| create-party-post | 17 | 17 | 1.0 |
| host-alerts-approve | 47 | 47 | 2.8 |
| lounge-scroll | 217 | 217 | 12.8 |
| my-page | 29 | 29 | 1.7 |
| post-detail | 485 | 485 | 28.7 |
| profile | 151 | 151 | 8.9 |

## Stage R3-3

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1368 | 187 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 939 | 191 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 200 | 149 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1272 | 127 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 866 | 126 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 66 | 127 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 28 | 95 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 212 | 128 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 212 | 127 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 212 | 126 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 212 | 127 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 58 | 128 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 154 | 121 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 78 | 262 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 14 | 144 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 14 | 159 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 89 | 129 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 89 | 139 | 0.00 | 0 | PASS |
| WS open /ws-chat | 89 | 130 | 0.00 | 0 | PASS |
| STOMP CONNECT | 89 | 165 | 0.00 | 0 | PASS |
| STOMP SEND echo | 166 | 176 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 154 | 154 | 7.7 |
| app-open | 540 | 540 | 27.1 |
| apply | 78 | 78 | 3.9 |
| chat | 89 | 89 | 4.5 |
| create-party-post | 14 | 14 | 0.7 |
| host-alerts-approve | 58 | 58 | 2.9 |
| lounge-scroll | 274 | 274 | 13.7 |
| my-page | 30 | 30 | 1.5 |
| post-detail | 578 | 578 | 29.0 |
| profile | 180 | 180 | 9.0 |

## Stage R3-3.5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1614 | 183 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1019 | 183 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 215 | 120 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1526 | 118 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 969 | 120 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 74 | 116 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 41 | 117 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 219 | 133 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 219 | 117 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 219 | 117 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 219 | 115 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 73 | 118 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 146 | 121 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 86 | 193 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 20 | 146 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 20 | 130 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 123 | 118 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 123 | 114 | 0.00 | 0 | PASS |
| WS open /ws-chat | 123 | 126 | 0.00 | 0 | PASS |
| STOMP CONNECT | 123 | 133 | 0.00 | 0 | PASS |
| STOMP SEND echo | 233 | 155 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 146 | 146 | 6.4 |
| app-open | 630 | 630 | 27.5 |
| apply | 86 | 86 | 3.7 |
| chat | 123 | 123 | 5.4 |
| create-party-post | 20 | 20 | 0.9 |
| host-alerts-approve | 73 | 73 | 3.2 |
| lounge-scroll | 334 | 334 | 14.6 |
| my-page | 37 | 37 | 1.6 |
| post-detail | 653 | 653 | 28.5 |
| profile | 193 | 193 | 8.4 |

## Stage R3-4

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 1870 | 179 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1222 | 191 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 262 | 148 | 0.00 | 0 | PASS |
| GET /users/me/parties | 1728 | 115 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1136 | 119 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 65 | 225 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 40 | 95 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 273 | 123 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 273 | 120 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 273 | 128 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 273 | 127 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 74 | 118 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 199 | 127 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 117 | 218 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 4 | 275 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 26 | 144 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 26 | 139 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 131 | 122 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 131 | 136 | 0.00 | 0 | PASS |
| WS open /ws-chat | 131 | 126 | 0.00 | 0 | PASS |
| STOMP CONNECT | 131 | 153 | 0.00 | 0 | PASS |
| STOMP SEND echo | 246 | 166 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 199 | 199 | 7.4 |
| app-open | 720 | 720 | 26.8 |
| apply | 117 | 117 | 4.3 |
| chat | 131 | 131 | 4.9 |
| create-party-post | 26 | 26 | 1.0 |
| host-alerts-approve | 74 | 74 | 2.8 |
| lounge-scroll | 404 | 404 | 15.0 |
| my-page | 31 | 31 | 1.2 |
| post-detail | 747 | 747 | 27.8 |
| profile | 241 | 241 | 9.0 |

## Stage R3-5

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2267 | 191 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1498 | 208 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 311 | 159 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2222 | 125 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1418 | 130 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 60 | 218 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 32 | 120 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 328 | 124 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 328 | 129 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 328 | 130 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 328 | 124 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 83 | 119 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 245 | 121 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 124 | 266 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 26 | 169 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 26 | 196 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 198 | 139 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 198 | 132 | 0.00 | 0 | PASS |
| WS open /ws-chat | 198 | 128 | 0.00 | 0 | PASS |
| STOMP CONNECT | 198 | 174 | 0.00 | 0 | PASS |
| STOMP SEND echo | 369 | 187 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 245 | 245 | 7.4 |
| app-open | 900 | 900 | 27.2 |
| apply | 124 | 124 | 3.7 |
| chat | 198 | 198 | 6.0 |
| create-party-post | 26 | 26 | 0.8 |
| host-alerts-approve | 83 | 83 | 2.5 |
| lounge-scroll | 441 | 441 | 13.3 |
| my-page | 49 | 49 | 1.5 |
| post-detail | 951 | 951 | 28.7 |
| profile | 294 | 294 | 8.9 |

## Stage R3-6

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 2695 | 229 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 1824 | 310 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 355 | 193 | 0.00 | 0 | PASS |
| GET /users/me/parties | 2621 | 142 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 1676 | 157 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 63 | 197 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 32 | 106 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 406 | 147 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 406 | 162 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 406 | 149 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 406 | 148 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 106 | 121 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 300 | 140 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 169 | 410 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 0 | - | 0.00 | 0 | NOT_RUN |
| POST /parties | 31 | 175 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 31 | 178 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 217 | 200 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 217 | 156 | 0.00 | 0 | PASS |
| WS open /ws-chat | 217 | 128 | 0.00 | 0 | PASS |
| STOMP CONNECT | 217 | 264 | 0.00 | 0 | PASS |
| STOMP SEND echo | 411 | 349 | 0.00 | 0 | PASS |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 300 | 300 | 7.7 |
| app-open | 1078 | 1078 | 27.5 |
| apply | 169 | 169 | 4.3 |
| chat | 217 | 217 | 5.5 |
| create-party-post | 31 | 31 | 0.8 |
| host-alerts-approve | 106 | 106 | 2.7 |
| lounge-scroll | 508 | 508 | 13.0 |
| my-page | 62 | 62 | 1.6 |
| post-detail | 1121 | 1121 | 28.6 |
| profile | 324 | 324 | 8.3 |

## Stage R3-8

| API | samples | p95 ms | failure % | expected | state |
|---|---|---|---|---|---|
| GET /posts | 3621 | 494 | 0.00 | 0 | PASS |
| GET /posts/{uuid} | 2431 | 656 | 0.00 | 0 | PASS |
| GET /posts/author/{uuid} | 460 | 413 | 0.00 | 0 | PASS |
| GET /users/me/parties | 3474 | 284 | 0.00 | 0 | PASS |
| GET /users/{uuid}/basic-info | 2170 | 284 | 0.00 | 0 | PASS |
| POST /posts/img/thumbnail/par/download | 70 | 281 | 0.00 | 0 | PASS |
| POST /posts/{uuid}/img/original/par/download | 35 | 98 | 0.00 | 0 | INSUFFICIENT |
| POST /users/img/profile/thumbnail/par/download | 0 | - | 0.00 | 0 | NOT_RUN |
| GET /notification-center/notices | 568 | 282 | 0.00 | 0 | PASS |
| GET /notification-center/received-applications | 568 | 275 | 0.00 | 0 | PASS |
| GET /notification-center/sent-applications | 568 | 302 | 0.00 | 0 | PASS |
| POST /notification-center/notices/read | 568 | 289 | 0.00 | 0 | PASS |
| POST /notification-center/received-applications/read | 156 | 264 | 0.00 | 0 | PASS |
| POST /notification-center/sent-applications/read | 412 | 275 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests | 196 | 778 | 0.00 | 0 | PASS |
| POST /parties/{uuid}/join-requests/{applicant}/approve | 4 | 1425 | 0.00 | 0 | INSUFFICIENT |
| POST /parties | 48 | 311 | 0.00 | 0 | INSUFFICIENT |
| POST /posts | 48 | 375 | 0.00 | 0 | INSUFFICIENT |
| GET /chat/rooms/{uuid}/messages | 273 | 489 | 0.00 | 0 | PASS |
| POST /chat/rooms/{uuid}/read | 273 | 323 | 0.00 | 0 | PASS |
| WS open /ws-chat | 273 | 131 | 0.00 | 0 | PASS |
| STOMP CONNECT | 273 | 2480 | 0.00 | 0 | FAIL |
| STOMP SEND echo | 517 | 2168 | 0.00 | 0 | FAIL |

| flow | started | finished | share % |
|---|---|---|---|
| alerts | 412 | 412 | 7.9 |
| app-open | 1440 | 1440 | 27.7 |
| apply | 196 | 196 | 3.8 |
| chat | 273 | 273 | 5.3 |
| create-party-post | 48 | 48 | 0.9 |
| host-alerts-approve | 156 | 156 | 3.0 |
| lounge-scroll | 693 | 693 | 13.3 |
| my-page | 75 | 75 | 1.4 |
| post-detail | 1486 | 1486 | 28.6 |
| profile | 413 | 413 | 8.0 |

