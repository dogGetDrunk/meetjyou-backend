package com.dogGetDrunk.meetjyou.common.web

import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.MethodParameter
import org.springframework.data.domain.Pageable
import org.springframework.data.web.SortHandlerMethodArgumentResolver
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/**
 * Lets only the declared `sort` names through, before anything is queried. A request without `sort` is
 * not checked: its order comes from server code, and a bad one there stays a 500.
 */
class SortAllowlistInterceptor : HandlerInterceptor {

    // The parser the paged arguments are resolved with, so what is checked is what would be sorted by.
    private val sortResolver = SortParser()

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        if (handler !is HandlerMethod) return true
        handler.methodParameters
            .filter { Pageable::class.java.isAssignableFrom(it.parameterType) }
            .forEach { validateSort(request, it) }
        return true
    }

    private fun validateSort(request: HttpServletRequest, parameter: MethodParameter) {
        if (request.getParameterValues(sortResolver.parameterName(parameter)) == null) return
        val allowed = parameter.getParameterAnnotation(SortableBy::class.java)?.list?.names.orEmpty()
        val sort = sortResolver.resolveArgument(parameter, null, ServletWebRequest(request), null)
        if (sort.any { it.property !in allowed || it.isIgnoreCase }) {
            throw InvalidInputException(value = SORT_VALUE, message = "Sort is not allowed on this list.")
        }
    }

    /** Also names the request parameter a paged argument reads, which a qualifier changes. */
    private class SortParser : SortHandlerMethodArgumentResolver() {
        fun parameterName(parameter: MethodParameter): String = getSortParameter(parameter)
    }

    private companion object {
        /** Told to the client as the input that was wrong. */
        const val SORT_VALUE = "sort"
    }
}
