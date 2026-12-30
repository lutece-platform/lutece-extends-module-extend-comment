/*
 * Copyright (c) 2002-2021, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.extend.modules.comment.web;

import java.io.IOException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.ConstraintViolation;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import fr.paris.lutece.plugins.extend.modules.comment.business.AddCommentPosition;
import fr.paris.lutece.plugins.extend.modules.comment.business.Comment;
import fr.paris.lutece.plugins.extend.modules.comment.business.config.CommentExtenderConfig;
import fr.paris.lutece.plugins.extend.modules.comment.service.CommentListenerService;
import fr.paris.lutece.plugins.extend.modules.comment.service.CommentPlugin;
import fr.paris.lutece.plugins.extend.modules.comment.service.ICommentService;
import fr.paris.lutece.plugins.extend.modules.comment.service.extender.CommentResourceExtender;
import fr.paris.lutece.plugins.extend.modules.comment.util.constants.CommentConstants;
import fr.paris.lutece.plugins.extend.service.ExtendPlugin;
import fr.paris.lutece.plugins.extend.service.extender.IResourceExtenderService;
import fr.paris.lutece.plugins.extend.service.extender.config.IResourceExtenderConfigService;
import fr.paris.lutece.plugins.extend.service.extender.history.IResourceExtenderHistoryService;
import fr.paris.lutece.portal.business.mailinglist.Recipient;
import fr.paris.lutece.portal.service.captcha.ICaptchaService;
import fr.paris.lutece.portal.service.content.XPageAppService;
import fr.paris.lutece.portal.service.i18n.I18nService;
import fr.paris.lutece.portal.service.mail.MailService;
import fr.paris.lutece.portal.service.mailinglist.AdminMailingListService;
import fr.paris.lutece.portal.service.message.MessageHtml;
import fr.paris.lutece.portal.service.message.SiteMessage;
import fr.paris.lutece.portal.service.message.SiteMessageException;
import fr.paris.lutece.portal.service.message.SiteMessageService;
import fr.paris.lutece.portal.service.plugin.Plugin;
import fr.paris.lutece.portal.service.prefs.UserPreferencesService;
import fr.paris.lutece.portal.service.security.LuteceUser;
import fr.paris.lutece.portal.service.security.SecurityService;
import fr.paris.lutece.portal.service.security.ISecurityTokenService;
import fr.paris.lutece.portal.service.security.SecurityTokenService;
import fr.paris.lutece.portal.service.security.UserNotSignedException;
import fr.paris.lutece.portal.service.template.AppTemplateService;
import fr.paris.lutece.portal.service.template.HtmlMarkup;
import fr.paris.lutece.portal.service.util.AppPathService;
import fr.paris.lutece.portal.service.util.RepeatedErrorLog;
import fr.paris.lutece.portal.util.mvc.utils.MVCUtils;
import fr.paris.lutece.portal.web.LocalVariables;
import fr.paris.lutece.portal.web.constants.Messages;
import fr.paris.lutece.portal.web.util.LocalizedDelegatePaginator;
import fr.paris.lutece.portal.web.xpages.XPage;
import fr.paris.lutece.portal.web.xpages.XPageApplication;
import fr.paris.lutece.util.beanvalidation.BeanValidationUtil;
import fr.paris.lutece.util.html.HtmlTemplate;
import fr.paris.lutece.util.html.IPaginator;
import fr.paris.lutece.util.html.Paginator;
import fr.paris.lutece.util.http.SecurityUtil;
import fr.paris.lutece.util.url.UrlItem;


import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import fr.paris.lutece.plugins.extend.modules.comment.util.CommentUtils;
import jakarta.inject.Named;
import jakarta.enterprise.inject.Instance;

/**
 * 
 * CommentApp
 * 
 */
@RequestScoped
@Named( "extend-comment.xpage.extend-comment" )
public class CommentApp implements XPageApplication
{
    private static final Logger LOGGER = LogManager.getLogger( );
    private static final RepeatedErrorLog COMMENT_ERRORS = new RepeatedErrorLog( LOGGER );
    //
    private static final String MESSAGE_STOP_GENERIC_MESSAGE = "module.extend.comment.message.stop.genericMessage";
    private static final String MESSAGE_ERROR_BAD_JCAPTCHA = "module.extend.comment.message.error.badJcaptcha";

    // PROPERTIES
    private static final String PROPERTY_USE_CAPTCHA = "module.extend.comment.useCaptcha";
    private static final String PROPERTY_USER_INFO_EMAIL = "module.extend.comment.userInfo.email";

    // MARKS
    private static final String MARK_CAPTCHA = "captcha";
    private static final String MARK_IS_ACTIVE_CAPTCHA = "is_active_captcha";

    // TEMPLATES
    private static final String TEMPLATE_XPAGE_VIEW_COMMENTS = "skin/plugins/extend/modules/comment/view_comments.html";
    private static final String TEMPLATE_XPAGE_ADD_COMMENT = "skin/plugins/extend/modules/comment/add_comment.html";
    private static final String TEMPLATE_XPAGE_MESSAGE_COMMENT_CREATED = "skin/plugins/extend/modules/comment/message_comment_created.html";
    private static final String TEMPLATE_COMMENT_NOTIFY_MESSAGE = "skin/plugins/extend/modules/comment/comment_notify_message.html";

    // Jsp redirections
    private static final String JSP_PORTAL = "jsp/site/Portal.jsp";
    private static final String JSP_URL_DEFAULT_POST_BACK = "jsp/site/Portal.jsp?page=extend-comment";

    // CONSTANTS
    private static final String HTML_BR = "<br />";
    private static final String CONSTANT_AND = "&";
    private static final String CONSTANT_AND_HTML = "%26";

    // VARIABLES
    @Inject
    private ICommentService _commentService;

    @Inject
    @Named( "extend-comment.commentExtenderConfigService" )
    private IResourceExtenderConfigService _configService;

    @Inject
    private IResourceExtenderService _resourceExtenderService;

    @Inject
    private IResourceExtenderHistoryService _resourceHistoryService;

    @Inject
    private ISecurityTokenService _securityTokenService;

    @Inject
    @ConfigProperty( name = CommentConstants.PROPERTY_DEFAULT_LIST_COMMENTS_PER_PAGE, defaultValue = "50" )
    private int _nDefaultItemsPerPage;

    @Inject
    @ConfigProperty( name = PROPERTY_USE_CAPTCHA, defaultValue = "true" )
    private boolean _bUseCaptcha;

    @Inject
    @ConfigProperty( name = PROPERTY_USER_INFO_EMAIL, defaultValue = "user.business-info.online.email" )
    private String _strUserInfoEmail;

    @Inject
    @Named( fr.paris.lutece.portal.service.util.BeanUtils.BEAN_CAPTCHA_SERVICE )
    private Instance<ICaptchaService> _captchaService;

    /**
     * {@inheritDoc}
     */
    @Override
    public XPage getPage( HttpServletRequest request, int nMode, Plugin plugin ) throws UserNotSignedException, SiteMessageException
    {
        XPage page = null;

        // Check if the extender is indeed in the parameters
        String strIdExtendableResource = request.getParameter( CommentConstants.PARAMETER_ID_EXTENDABLE_RESOURCE );
        String strExtendableResourceType = request.getParameter( CommentConstants.PARAMETER_EXTENDABLE_RESOURCE_TYPE );

        if ( StringUtils.isBlank( strIdExtendableResource ) || StringUtils.isBlank( strExtendableResourceType ) )
        {
            SiteMessageService.setMessage( request, Messages.MANDATORY_FIELDS, SiteMessage.TYPE_STOP );
        }

        String strAction = request.getParameter( CommentConstants.PARAMETER_ACTION );

        if ( StringUtils.isNotBlank( strAction ) )
        {
            if ( CommentConstants.ACTION_ADD_COMMENT.equals( strAction ) )
            {
                page = getAddCommentPage( request, strIdExtendableResource, strExtendableResourceType );
            }
            else
                if ( CommentConstants.ACTION_DO_ADD_COMMENT.equals( strAction ) )
                {
                    page = doAddComment( request, strIdExtendableResource, strExtendableResourceType );
                }
                else
                    if ( CommentConstants.ACTION_CONFIRM_REMOVE_COMMENT.equals( strAction ) )
                    {
                        String strIdComment = String.valueOf( request.getParameter( CommentConstants.PARAMETER_ID_COMMENT ) );
                        String strFromUrl = (String) request.getSession( ).getAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.PARAMETER_FROM_URL );
                        if ( strFromUrl != null )
                        {
                            strFromUrl = strFromUrl.replaceAll( CONSTANT_AND, CONSTANT_AND_HTML );
                        }
                        Map<String, Object> requestParameters = new HashMap<String, Object>( );
                        requestParameters.put( CommentConstants.PARAMETER_PAGE, "extend-comment" );
                        requestParameters.put( MVCUtils.PARAMETER_ACTION, CommentConstants.ACTION_REMOVE_COMMENT );
                        requestParameters.put( CommentConstants.PARAMETER_ID_EXTENDABLE_RESOURCE, strIdExtendableResource );
                        requestParameters.put( CommentConstants.PARAMETER_EXTENDABLE_RESOURCE_TYPE, strExtendableResourceType );
                        requestParameters.put( CommentConstants.PARAMETER_ID_COMMENT, strIdComment );
                        requestParameters.put( CommentConstants.PARAMETER_CONFIRM_REMOVE_COMMENT, "1" );
                        requestParameters.put( CommentConstants.PARAMETER_FROM_URL, strFromUrl );
                        requestParameters.put( SecurityTokenService.PARAMETER_TOKEN, _securityTokenService.getToken( request,
                                getRemoveCommentTokenKey( strIdExtendableResource, strExtendableResourceType ) ) );
                        SiteMessageService.setMessage( request, CommentConstants.MESSAGE_CONFIRM_REMOVE_COMMENT, SiteMessage.TYPE_CONFIRMATION, JSP_PORTAL,
                                requestParameters );
                    }
                    else
                        if ( CommentConstants.ACTION_REMOVE_COMMENT.equals( strAction ) )
                        {
                            page = doRemoveComment( request, strIdExtendableResource, strExtendableResourceType );
                        }
        }

        if ( page == null )
        {
            page = getViewCommentPage( request, strIdExtendableResource, strExtendableResourceType );
        }

        return page;
    }

    /**
     * Gets the view comment page.
     * 
     * @param request
     *            the request
     * @param strIdExtendableResource
     *            the str id extendable resource
     * @param strExtendableResourceType
     *            the str extendable resource type
     * @param strPostBackUrl
     *            The URL to use for post backs.
     * @return the view comment page
     */
    public String getViewCommentPageContent( HttpServletRequest request, String strIdExtendableResource, String strExtendableResourceType,
            String strPostBackUrl )
    {
        request.getSession( ).setAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.SESSION_COMMENT_POST_BACK_URL, strPostBackUrl );

        Integer nItemsPerPage = _nDefaultItemsPerPage;
        String strCurrentPageIndex = CommentConstants.CONSTANT_FIRST_PAGE_NUMBER;
        Boolean bIsAscSort = false;
        Object object = request.getSession( ).getAttribute( CommentConstants.SESSION_COMMENT_ITEMS_PER_PAGE );
        if ( object != null )
        {
            nItemsPerPage = (Integer) object;
        }
        // The page index kept in session is the one of the last resource displayed: another resource starts at its first page
        String strPageResource = strExtendableResourceType + ":" + strIdExtendableResource;
        object = request.getSession( ).getAttribute( CommentConstants.SESSION_COMMENT_CURRENT_PAGE_INDEX );
        if ( object != null && strPageResource.equals( request.getSession( ).getAttribute( CommentConstants.SESSION_COMMENT_CURRENT_PAGE_RESOURCE ) ) )
        {
            strCurrentPageIndex = (String) object;
        }
        object = request.getSession( ).getAttribute( CommentConstants.SESSION_COMMENT_IS_ASC_SORT );
        if ( object != null )
        {
            bIsAscSort = (Boolean) object;
        }

        String strSort = request.getParameter( CommentConstants.MARK_ASC_SORT );
        if ( !StringUtils.isEmpty( strSort ) )
        {
            bIsAscSort = Boolean.parseBoolean( strSort );
        }

        String strFromUrl = request.getParameter( CommentConstants.PARAMETER_FROM_URL );
        if ( CommentConstants.FROM_SESSION.equals( strFromUrl ) )
        {
            strFromUrl = (String) request.getSession( ).getAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.PARAMETER_FROM_URL );
        }
        if ( StringUtils.isEmpty( strFromUrl ) )
        {
            strFromUrl = request.getHeader( CommentConstants.PARAMETER_REFERER );
        }
        if ( strFromUrl != null )
        {
            strFromUrl = strFromUrl.replace( CONSTANT_AND, CONSTANT_AND_HTML );
        }
        request.getSession( ).setAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.PARAMETER_FROM_URL, strFromUrl );

        strCurrentPageIndex = Paginator.getPageIndex( request, Paginator.PARAMETER_PAGE_INDEX, strCurrentPageIndex );
        int nOldITemsPerPage = nItemsPerPage;
        nItemsPerPage = Paginator.getItemsPerPage( request, Paginator.PARAMETER_ITEMS_PER_PAGE, nItemsPerPage, _nDefaultItemsPerPage );
        if ( nItemsPerPage <= 0 )
        {
            nItemsPerPage = _nDefaultItemsPerPage;
        }
        // If we changed the number of items per page, we go back to the first page
        if ( nItemsPerPage != nOldITemsPerPage )
        {
            strCurrentPageIndex = CommentConstants.CONSTANT_FIRST_PAGE_NUMBER;
        }
        UrlItem urlSort = new UrlItem( strPostBackUrl );
        urlSort.addParameter( CommentConstants.MARK_ID_EXTENDABLE_RESOURCE, strIdExtendableResource );
        urlSort.addParameter( CommentConstants.MARK_EXTENDABLE_RESOURCE_TYPE, strExtendableResourceType );
        urlSort.addParameter( CommentConstants.MARK_ASC_SORT, strSort );
        if ( StringUtils.isNotEmpty( strFromUrl ) )
        {
            urlSort.addParameter( CommentConstants.PARAMETER_FROM_URL, CommentConstants.FROM_SESSION );
        }
        boolean bGetSubComments = false;
        boolean bUseBBCodeEditor = false;
        boolean bAllowSubComments = false;
        boolean bEnableAuthMode = false;
        String strAdminBadge = StringUtils.EMPTY;
        CommentExtenderConfig config = _configService.find( CommentResourceExtender.EXTENDER_TYPE_COMMENT, strIdExtendableResource,
                strExtendableResourceType );
        if ( config != null )
        {
            bGetSubComments = config.getAuthorizeSubComments( );
            bUseBBCodeEditor = config.getUseBBCodeEditor( );
            bAllowSubComments = config.getAuthorizeSubComments( );
            bEnableAuthMode = config.isEnabledAuthMode( );
            strAdminBadge = config.getAdminBadge( );
        }
        int nItemsCount = _commentService.getCommentNb( strIdExtendableResource, strExtendableResourceType, true, true );
        strCurrentPageIndex = String.valueOf( boundPageIndex( strCurrentPageIndex, nItemsCount, nItemsPerPage ) );
        int nItemsOffset = nItemsPerPage * ( Integer.parseInt( strCurrentPageIndex ) - 1 );

        List<Comment> listItems = _commentService.findByResource( strIdExtendableResource, strExtendableResourceType, true, null, bIsAscSort, nItemsOffset,
                nItemsPerPage, bGetSubComments );

        IPaginator<Comment> paginator = new LocalizedDelegatePaginator<Comment>( listItems, nItemsPerPage, urlSort.getUrl( ), Paginator.PARAMETER_PAGE_INDEX,
                strCurrentPageIndex, nItemsCount, request.getLocale( ) );

        Map<String, Object> model = new HashMap<String, Object>( );
        model.put( CommentConstants.MARK_ID_EXTENDABLE_RESOURCE, strIdExtendableResource );
        model.put( CommentConstants.MARK_EXTENDABLE_RESOURCE_TYPE, strExtendableResourceType );
        model.put( CommentConstants.MARK_PAGINATOR, paginator );
        model.put( CommentConstants.MARK_ASC_SORT, strSort );
        model.put( CommentConstants.PARAMETER_FROM_URL, strFromUrl );
        model.put( CommentConstants.PARAMETER_ID_COMMENT, request.getParameter( CommentConstants.PARAMETER_ID_COMMENT ) );
        model.put( CommentConstants.MARK_USE_BBCODE, bUseBBCodeEditor );
        model.put( CommentConstants.MARK_ENABLE_AUTH_MODE, bEnableAuthMode );
        model.put( CommentConstants.MARK_ALLOW_SUB_COMMENTS, bAllowSubComments );
        model.put( CommentConstants.MARK_ADMIN_BADGE, strAdminBadge );
        model.put( CommentConstants.PARAMETER_POST_BACK_URL, strPostBackUrl );

        LuteceUser user = SecurityService.getInstance( ).getRegisteredUser( request );

        if ( user != null )
        {
            model.put( CommentConstants.MARK_REGISTERED_USER_EMAIL, user.getEmail( ) );
        }

        HtmlTemplate template = AppTemplateService.getTemplate( TEMPLATE_XPAGE_VIEW_COMMENTS, request.getLocale( ), model );

        HttpSession session = request.getSession( );
        session.setAttribute( CommentConstants.SESSION_COMMENT_ITEMS_PER_PAGE, nItemsPerPage );
        session.setAttribute( CommentConstants.SESSION_COMMENT_CURRENT_PAGE_INDEX, strCurrentPageIndex );
        session.setAttribute( CommentConstants.SESSION_COMMENT_CURRENT_PAGE_RESOURCE, strPageResource );
        session.setAttribute( CommentConstants.SESSION_COMMENT_IS_ASC_SORT, bIsAscSort );

        return template.getHtml( );
    }

    /**
     * Gets the view comment page.
     * 
     * @param request
     *            the request
     * @param strIdExtendableResource
     *            the str id extendable resource
     * @param strExtendableResourceType
     *            the str extendable resource type
     * @return the view comment page
     */
    public XPage getViewCommentPage( HttpServletRequest request, String strIdExtendableResource, String strExtendableResourceType )
    {
        XPage page = new XPage( );
        page.setTitle( I18nService.getLocalizedString( CommentConstants.PROPERTY_XPAGE_VIEW_COMMENTS_PAGE_TITLE, request.getLocale( ) ) );
        page.setPathLabel( I18nService.getLocalizedString( CommentConstants.PROPERTY_XPAGE_VIEW_COMMENTS_PATH_LABEL, request.getLocale( ) ) );

        page.setContent( getViewCommentPageContent( request, strIdExtendableResource, strExtendableResourceType, JSP_URL_DEFAULT_POST_BACK ) );
        return page;
    }

    /**
     * Gets the adds the comment page.
     * 
     * @param request
     *            the request
     * @param strIdExtendableResource
     *            the str id extendable resource
     * @param strExtendableResourceType
     *            the str extendable resource type
     * @return the adds the comment page
     */
    private XPage getAddCommentPage( HttpServletRequest request, String strIdExtendableResource, String strExtendableResourceType )
            throws UserNotSignedException
    {
        XPage page = new XPage( );

        page.setTitle( I18nService.getLocalizedString( CommentConstants.PROPERTY_XPAGE_ADD_COMMENT_PAGE_TITLE, request.getLocale( ) ) );
        page.setPathLabel( I18nService.getLocalizedString( CommentConstants.PROPERTY_XPAGE_ADD_COMMENT_PAGE_LABEL, request.getLocale( ) ) );

        String strFromUrl = request.getParameter( CommentConstants.PARAMETER_FROM_URL );
        if ( CommentConstants.FROM_SESSION.equals( strFromUrl ) )
        {
            strFromUrl = (String) request.getSession( ).getAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.PARAMETER_FROM_URL );
        }
        if ( StringUtils.isEmpty( strFromUrl ) )
        {
            strFromUrl = request.getHeader( CommentConstants.PARAMETER_REFERER );
        }
        if ( strFromUrl != null )
        {
            strFromUrl = strFromUrl.replace( CONSTANT_AND, CONSTANT_AND_HTML );
        }
        request.getSession( ).setAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.PARAMETER_FROM_URL, strFromUrl );

        CommentExtenderConfig config = _configService.find( CommentResourceExtender.EXTENDER_TYPE_COMMENT, strIdExtendableResource,
                strExtendableResourceType );

        if ( config != null )
        {
            Map<String, Object> model = new HashMap<String, Object>( );

            if ( config.isEnabledAuthMode( ) )
            {
                LuteceUser user = SecurityService.getInstance( ).getRegisteredUser( request );
                if ( user == null )
                {
                    throw new UserNotSignedException( );
                }
                model.put( CommentConstants.MARK_NICKNAME, UserPreferencesService.instance( ).getNickname( user ) );
            }
            model.put( CommentConstants.MARK_ADD_COMMENT_POSITION, config.getAddCommentPosition( ) );
            model.put( CommentConstants.MARK_COMMENT_CONFIG, config );
            model.put( CommentConstants.MARK_ID_EXTENDABLE_RESOURCE, strIdExtendableResource );
            model.put( CommentConstants.MARK_EXTENDABLE_RESOURCE_TYPE, strExtendableResourceType );
            model.put( CommentConstants.MARK_RESOURCE_EXTENDER_NAME,
                    _resourceExtenderService.getExtendableResourceName( strIdExtendableResource, strExtendableResourceType ) );
            model.put( CommentConstants.PARAMETER_FROM_URL, strFromUrl );
            model.put( CommentConstants.MARK_RETURN_TO_COMMENT_LIST,
                    Boolean.parseBoolean( request.getParameter( CommentConstants.MARK_RETURN_TO_COMMENT_LIST ) ) );
            model.put( CommentConstants.PARAMETER_ID_COMMENT, request.getParameter( CommentConstants.PARAMETER_ID_COMMENT ) );
            model.put( CommentConstants.MARK_WEBAPP_URL, AppPathService.getBaseUrl( request ) );
            model.put( CommentConstants.MARK_LOCALE, Locale.getDefault( ) );

            // CSRF token protecting the doAddComment action (one token per extendable resource)
            model.put( SecurityTokenService.MARK_TOKEN,
                    _securityTokenService.getToken( request, getAddCommentTokenKey( strIdExtendableResource, strExtendableResourceType ) ) );

            boolean bIsCaptchaEnabled = isCaptchaEnabled( );
            model.put( MARK_IS_ACTIVE_CAPTCHA, bIsCaptchaEnabled );

            if ( bIsCaptchaEnabled )
            {
                // HTML of the captcha service, written as is by the comment form
                model.put( MARK_CAPTCHA, HtmlMarkup.of( _captchaService.get( ).getHtmlCode( ) ) );
            }

            if ( SecurityService.isAuthenticationEnable( ) )
            {
                LuteceUser user = SecurityService.getInstance( ).getRegisteredUser( request );

                if ( user != null )
                {
                    model.put( CommentConstants.MARK_MYLUTECE_USER, user );
                }
            }

            HtmlTemplate template = AppTemplateService.getTemplate( TEMPLATE_XPAGE_ADD_COMMENT, request.getLocale( ), model );

            page.setContent( template.getHtml( ) );
        }
        else
        {
            return redirectToLastUrl( request, CommentConstants.MESSAGE_ERROR_GENERIC_MESSAGE, strIdExtendableResource );
        }
        return page;
    }

    /**
     * Do add comment.
     * 
     * @param request
     *            the request
     * @param strIdExtendableResource
     *            the str id extendable resource
     * @param strExtendableResourceType
     *            the str extendable resource type
     * @return The page to display, or null to display the default page
     * @throws SiteMessageException
     *             the site message exception
     */
    private XPage doAddComment( HttpServletRequest request, String strIdExtendableResource, String strExtendableResourceType )
            throws SiteMessageException, UserNotSignedException
    {
        // CSRF protection: reject forged requests (missing or invalid security token)
        if ( !_securityTokenService.validate( request, getAddCommentTokenKey( strIdExtendableResource, strExtendableResourceType ) ) )
        {
            SiteMessageService.setMessage( request, CommentConstants.MESSAGE_ERROR_GENERIC_MESSAGE, SiteMessage.TYPE_STOP );
        }

        Comment comment = new Comment( );
        LuteceUser user = null;
        populateComment( comment, request );

        // Test the captcha
        if ( isCaptchaEnabled( ) && !_captchaService.get( ).validate( request ) )
        {
            SiteMessageService.setMessage( request, MESSAGE_ERROR_BAD_JCAPTCHA, SiteMessage.TYPE_STOP );
        }

        CommentExtenderConfig config = _configService.find( CommentResourceExtender.EXTENDER_TYPE_COMMENT, strIdExtendableResource,
                strExtendableResourceType );
        // test authentication if needed
        if ( config != null && config.isEnabledAuthMode( ) )
        {
            user = SecurityService.getInstance( ).getRegisteredUser( request );
            if ( user == null )
            {
                throw new UserNotSignedException( );
            }
            // The author is the signed-in user: the name and email sent by the client are ignored
            comment.setName( getAuthorName( user ) );
            comment.setEmail( getAuthorEmail( user ) );
        }

        // Check mandatory fields
        Set<ConstraintViolation<Comment>> constraintViolations = BeanValidationUtil.validate( comment );

        if ( constraintViolations.size( ) > 0 )
        {
            // The messages of the constraints, separated by line breaks
            Object [ ] params = {
                    MessageHtml.of( buildStopMessage( constraintViolations ) )
            };

            SiteMessageService.setMessage( request, MESSAGE_STOP_GENERIC_MESSAGE, params, SiteMessage.TYPE_STOP );
        }

        if ( StringUtils.isBlank( comment.getName( ) ) || StringUtils.isBlank( comment.getComment( ) ) || StringUtils.isBlank( comment.getEmail( ) ) )
        {
            SiteMessageService.setMessage( request, Messages.MANDATORY_FIELDS, SiteMessage.TYPE_STOP );
        }

        if ( config != null )
        {
            if ( config.isEnabledAuthMode( ) )
            {
                String strParamError = CommentListenerService.checkComment( comment.getComment( ), strExtendableResourceType,
                        comment.getIdExtendableResource( ), user.getName( ) );
                Object [ ] paramsError = {
                        strParamError
                };

                if ( strParamError != null && StringUtils.isNotEmpty( strParamError ) )
                {
                    SiteMessageService.setMessage( request, MESSAGE_STOP_GENERIC_MESSAGE, paramsError, SiteMessage.TYPE_STOP );
                }

                comment.setLuteceUserName( user.getName( ) );
            }

            comment.setIpAddress( SecurityUtil.getRealIp( request ) );
            comment.setIdExtendableResource( strIdExtendableResource );
            comment.setExtendableResourceType( strExtendableResourceType );
            comment.setPublished( !config.isModerated( ) );
            if ( !config.getAuthorizeSubComments( ) )
            {
                comment.setIdParentComment( 0 );
            }
            boolean bIsCreated = false;

            comment.setComment( comment.getComment( ).replaceAll( "\r", "<br />" ) );
            try
            {
                _commentService.create( comment, request );
                bIsCreated = true;
            }
            catch( Exception ex )
            {
                // Something wrong happened... a database check might be needed
                // The message of the exception may quote what the visitor typed
                COMMENT_ERRORS.errorWithoutException( "create", "A comment was not created: " + RepeatedErrorLog.describe( ex ), ex );
                // Revert
                _commentService.remove( comment.getIdComment( ) );

                SiteMessageService.setMessage( request, CommentConstants.MESSAGE_ERROR_GENERIC_MESSAGE, SiteMessage.TYPE_ERROR );
            }

            if ( bIsCreated )
            {
                // Add to the resource extender history
                _resourceHistoryService.create( CommentResourceExtender.EXTENDER_TYPE_COMMENT, strIdExtendableResource, strExtendableResourceType,
                        CommentUtils.getLuteceUserGuid( request ), request.getRemoteAddr( ) );

                // Notify the mailing list
                sendCommentNotification( request, comment, config );

                XPage page = new XPage( );
                page.setTitle( I18nService.getLocalizedString( CommentConstants.PROPERTY_XPAGE_ADD_COMMENT_PAGE_TITLE, request.getLocale( ) ) );
                page.setPathLabel( I18nService.getLocalizedString( CommentConstants.PROPERTY_XPAGE_ADD_COMMENT_PAGE_LABEL, request.getLocale( ) ) );

                String strPostBackUrl = (String) request.getSession( )
                        .getAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.SESSION_COMMENT_POST_BACK_URL );
                if ( strPostBackUrl == null )
                {
                    strPostBackUrl = JSP_URL_DEFAULT_POST_BACK;
                }

                String strFromUrl = request.getParameter( CommentConstants.PARAMETER_FROM_URL );
                if ( CommentConstants.FROM_SESSION.equals( strFromUrl ) )
                {
                    strFromUrl = (String) request.getSession( ).getAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.PARAMETER_FROM_URL );
                }
                if ( strFromUrl != null )
                {
                    strFromUrl = strFromUrl.replaceAll( CONSTANT_AND_HTML, CONSTANT_AND );
                }

                if ( !request.getParameter( "page" ).equals( CommentPlugin.PLUGIN_NAME ) && config.getAddCommentPosition( ) != AddCommentPosition.NEW_PAGE )
                {
                    return redirectToLastUrl( request, config.getMessageCommentCreated( ), strIdExtendableResource );
                }

                Map<String, Object> model = new HashMap<String, Object>( );

                model.put( CommentConstants.MARK_MESSAGE_COMMENT_CREATED, config.getMessageCommentCreated( ) );
                model.put( CommentConstants.MARK_ID_EXTENDABLE_RESOURCE, strIdExtendableResource );
                model.put( CommentConstants.MARK_EXTENDABLE_RESOURCE_TYPE, strExtendableResourceType );
                model.put( CommentConstants.PARAMETER_ID_COMMENT,

                        comment.getIdParentComment( ) == 0 ? comment.getIdComment( ) : comment.getIdParentComment( ) );
                model.put( CommentConstants.PARAMETER_POST_BACK_URL, strPostBackUrl );
                model.put( CommentConstants.MARK_RETURN_TO_COMMENT_LIST,
                        Boolean.parseBoolean( request.getParameter( CommentConstants.MARK_RETURN_TO_COMMENT_LIST ) ) );
                model.put( CommentConstants.PARAMETER_FROM_URL, strFromUrl );

                HtmlTemplate template = AppTemplateService.getTemplate( TEMPLATE_XPAGE_MESSAGE_COMMENT_CREATED, request.getLocale( ), model );

                page.setContent( template.getHtml( ) );

                return page;
            }
            return null;
        }
        redirectToLastUrl( request, CommentConstants.MESSAGE_ERROR_GENERIC_MESSAGE, strIdExtendableResource );
        return null;
    }

    private XPage redirectToLastUrl( HttpServletRequest request, String message, String strIdExtendableResource )
    {
        request.getSession( ).setAttribute( CommentConstants.SESSION_COMMENT_ADD_MESSAGE_RESULT + strIdExtendableResource, message );
        HttpServletResponse response = LocalVariables.getResponse( );
        UrlItem url = new UrlItem( (String) request.getSession( ).getAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.PARAMETER_FROM_URL ) );
        url.setAnchor( CommentConstants.ADD_COMMENT_MESSAGE_RESULT_ANCHOR );
        sendSafeRedirect( request, url.getUrl( ) );
        return new XPage( );
    }

    /**
     * Redirects to an internal URL only. An external or malformed URL (open redirect attempt) is replaced by the base URL of the site.
     *
     * @param request
     *            the request
     * @param strUrl
     *            the URL to redirect to
     */
    private static void sendSafeRedirect( HttpServletRequest request, String strUrl )
    {
        HttpServletResponse response = LocalVariables.getResponse( );
        try
        {
            if ( StringUtils.isNotBlank( strUrl ) && SecurityUtil.isInternalRedirectUrlSafe( strUrl, request ) )
            {
                response.sendRedirect( strUrl );
            }
            else
            {
                // The core writes the warning of a refused url: this line only tells which screen it comes from
                LOGGER.debug( "The url to go back to after a comment is refused, the visitor is sent to the root of the site" );
                response.sendRedirect( AppPathService.getBaseUrl( request ) );
            }
        }
        catch( IOException e )
        {
            LOGGER.debug( "The redirect after a comment was not sent to the visitor", e );
        }
    }

    /**
     * Populates a comment from the request parameters. Only the fields a visitor may set are read: the other fields (admin comment, pinned, published,
     * order, id...) get their default value, whatever the request contains.
     *
     * @param comment
     *            the comment to populate
     * @param request
     *            the request
     */
    private void populateComment( Comment comment, HttpServletRequest request )
    {
        comment.setIdExtendableResource( request.getParameter( CommentConstants.PARAMETER_ID_EXTENDABLE_RESOURCE ) );
        comment.setExtendableResourceType( request.getParameter( CommentConstants.PARAMETER_EXTENDABLE_RESOURCE_TYPE ) );
        comment.setName( request.getParameter( CommentConstants.PARAMETER_NAME ) );
        comment.setEmail( request.getParameter( CommentConstants.PARAMETER_EMAIL ) );
        comment.setComment( request.getParameter( CommentConstants.PARAMETER_COMMENT ) );

        int nIdParentComment = 0;
        String strIdParentComment = request.getParameter( CommentConstants.PARAMETER_ID_PARENT_COMMENT );
        if ( StringUtils.isNumeric( strIdParentComment ) )
        {
            nIdParentComment = Integer.parseInt( strIdParentComment );
            if ( nIdParentComment > 0 )
            {
                // A reply to a reply is attached to the top level comment
                Comment parentComment = _commentService.findByPrimaryKey( nIdParentComment );
                // The parent must be a comment of the same resource: a reply never goes under the comment of another resource
                if ( parentComment == null || !StringUtils.equals( parentComment.getIdExtendableResource( ), comment.getIdExtendableResource( ) )
                        || !StringUtils.equals( parentComment.getExtendableResourceType( ), comment.getExtendableResourceType( ) ) )
                {
                    nIdParentComment = 0;
                }
                else
                    if ( parentComment.getIdParentComment( ) > 0 )
                    {
                        nIdParentComment = parentComment.getIdParentComment( );
                    }
            }
        }
        comment.setIdParentComment( nIdParentComment );

        Timestamp currentDate = new Timestamp( System.currentTimeMillis( ) );
        comment.setDateComment( currentDate );
        comment.setDateLastModif( currentDate );

        comment.setIdComment( 0 );
        comment.setIsAdminComment( false );
        comment.setPinned( false );
        comment.setCommentOrder( 0 );
        comment.setIsImportant( false );
        comment.setPublished( false );
        comment.setIpAddress( SecurityUtil.getRealIp( request ) );
    }

    /**
     * Gets the name of a signed-in author: first name and last name of the account, or its nickname when the account has no name.
     *
     * @param user
     *            the signed-in user
     * @return the author name
     */
    private static String getAuthorName( LuteceUser user )
    {
        String strFullName = Stream.of( user.getFirstName( ), user.getLastName( ) ).filter( StringUtils::isNotBlank ).collect( Collectors.joining( " " ) );
        if ( StringUtils.isBlank( strFullName ) )
        {
            strFullName = Objects.toString( UserPreferencesService.instance( ).getNickname( user ), StringUtils.EMPTY );
        }
        return strFullName;
    }

    /**
     * Gets the email of a signed-in author: the configured user info, or the account email.
     *
     * @param user
     *            the signed-in user
     * @return the author email
     */
    private String getAuthorEmail( LuteceUser user )
    {
        String strEmail = user.getUserInfo( _strUserInfoEmail );
        return StringUtils.isNotBlank( strEmail ) ? strEmail : user.getEmail( );
    }

    /**
     * Builds the CSRF token key of the remove comment action, scoped to an extendable resource.
     *
     * @param strIdExtendableResource
     *            the extendable resource id
     * @param strExtendableResourceType
     *            the extendable resource type
     * @return the token key
     */
    private static String getRemoveCommentTokenKey( String strIdExtendableResource, String strExtendableResourceType )
    {
        return CommentConstants.ACTION_REMOVE_COMMENT + "_" + strIdExtendableResource + "_" + strExtendableResourceType;
    }

    /**
     * Builds the CSRF token key of the add comment action, scoped to an extendable resource.
     *
     * @param strIdExtendableResource
     *            the extendable resource id
     * @param strExtendableResourceType
     *            the extendable resource type
     * @return the token key
     */
    public static String getAddCommentTokenKey( String strIdExtendableResource, String strExtendableResourceType )
    {
        return CommentConstants.ACTION_DO_ADD_COMMENT + "_" + strIdExtendableResource + "_" + strExtendableResourceType;
    }

    /**
     * Builds the stop message.
     * 
     * @param <A>
     *            the generic type
     * @param listErrors
     *            the list errors
     * @return the HTML of the message, to pass to a message as {@code MessageHtml.of( ... )}
     */
    private static <A> String buildStopMessage( Set<ConstraintViolation<A>> listErrors )
    {
        StringBuilder sbError = new StringBuilder( );

        if ( ( listErrors != null ) && !listErrors.isEmpty( ) )
        {
            for ( ConstraintViolation<A> error : listErrors )
            {
                sbError.append( error.getMessage( ) );
                sbError.append( HTML_BR );
            }
        }

        return sbError.toString( );
    }

    /**
     * Send comment notification.
     * 
     * @param request
     *            the request
     * @param comment
     *            the document comment
     * @param config
     *            the config
     */
    private void sendCommentNotification( HttpServletRequest request, Comment comment, CommentExtenderConfig config )
    {
        int nMailingListId = config.getIdMailingList( );
        Collection<Recipient> listRecipients = AdminMailingListService.getRecipients( nMailingListId );
        String strResourceUrl = listRecipients.isEmpty( ) ? StringUtils.EMPTY : getNotifiedResourceUrl( request, comment );

        for ( Recipient recipient : listRecipients )
        {
            Map<String, Object> model = new HashMap<String, Object>( );

            String strSenderEmail = comment.getEmail( );
            String strSenderName = comment.getName( );
            String strResourceName = _resourceExtenderService.getExtendableResourceName( comment.getIdExtendableResource( ),
                    comment.getExtendableResourceType( ) );

            Object [ ] params = {
                    strResourceName
            };
            String strSubject = I18nService.getLocalizedString( CommentConstants.MESSAGE_NOTIFY_SUBJECT, params, request.getLocale( ) );

            model.put( CommentConstants.MARK_ID_EXTENDABLE_RESOURCE, comment.getIdExtendableResource( ) );
            model.put( CommentConstants.MARK_EXTENDABLE_RESOURCE_TYPE, comment.getExtendableResourceType( ) );
            model.put( CommentConstants.MARK_RESOURCE_EXTENDER_NAME, strResourceName );
            model.put( CommentConstants.MARK_RESOURCE_EXTENDER_URL, strResourceUrl );
            model.put( CommentConstants.MARK_COMMENT, comment );

            HtmlTemplate template = AppTemplateService.getTemplate( TEMPLATE_COMMENT_NOTIFY_MESSAGE, request.getLocale( ), model );
            String strBody = template.getHtml( );

            MailService.sendMailHtml( recipient.getEmail( ), strSenderName, strSenderEmail, strSubject, strBody );
        }
    }

    /**
     * Gives the url of the comments of the resource, for the notification. It uses the url of the site given by the configuration.
     *
     * @param request
     *            the request
     * @param comment
     *            the comment
     * @return the url, empty when the url of the site is not known: the notification is then sent without link
     */
    private static String getNotifiedResourceUrl( HttpServletRequest request, Comment comment )
    {
        String strBaseUrl = AppPathService.getTrustedBaseUrl( request );

        if ( StringUtils.isBlank( strBaseUrl ) )
        {
            COMMENT_ERRORS.errorWithoutException( "notificationWithoutLink",
                    "The notification of a comment is sent without link: the url of the site is not known. Set lutece.prod.url." );

            return StringUtils.EMPTY;
        }

        UrlItem url = new UrlItem( strBaseUrl + AppPathService.getPortalUrl( ) );
        url.addParameter( XPageAppService.PARAM_XPAGE_APP, CommentPlugin.PLUGIN_NAME );
        url.addParameter( CommentConstants.PARAMETER_ID_EXTENDABLE_RESOURCE, comment.getIdExtendableResource( ) );
        url.addParameter( CommentConstants.PARAMETER_EXTENDABLE_RESOURCE_TYPE, comment.getExtendableResourceType( ) );

        return url.getUrl( );
    }

    /**
     * Tells whether the captcha is shown and checked.
     *
     * @return true when a captcha service is deployed and the captcha is enabled in the properties
     */
    private boolean isCaptchaEnabled( )
    {
        return _bUseCaptcha && _captchaService.isResolvable( );
    }

    /**
     * Removes comment
     * 
     * @param request
     * @param strIdExtendableResource
     * @param strExtendableResourceType
     * @return
     * @throws SiteMessageException
     * @throws UserNotSignedException
     */
    private XPage doRemoveComment( HttpServletRequest request, String strIdExtendableResource, String strExtendableResourceType )
            throws SiteMessageException, UserNotSignedException
    {
        String strConfirmRemoveComment = String.valueOf( request.getParameter( CommentConstants.PARAMETER_CONFIRM_REMOVE_COMMENT ) );
        String strIdComment = String.valueOf( request.getParameter( CommentConstants.PARAMETER_ID_COMMENT ) );

        // CSRF protection: the token is the one carried by the confirmation message
        if ( !_securityTokenService.validate( request, getRemoveCommentTokenKey( strIdExtendableResource, strExtendableResourceType ) ) )
        {
            SiteMessageService.setMessage( request, CommentConstants.MESSAGE_ERROR_CANNOT_DELETE, SiteMessage.TYPE_ERROR );
        }

        int nIdComment = Integer.parseInt( strIdComment );
        Comment comment = _commentService.findByPrimaryKey( nIdComment );
        LuteceUser user = null;

        CommentExtenderConfig config = _configService.find( CommentResourceExtender.EXTENDER_TYPE_COMMENT, strIdExtendableResource,
                strExtendableResourceType );

        if ( comment == null || strConfirmRemoveComment == null )
        {
            SiteMessageService.setMessage( request, CommentConstants.MESSAGE_ERROR_GENERIC_MESSAGE, SiteMessage.TYPE_ERROR );
        }

        // test authentication if needed
        if ( config != null && config.isEnabledAuthMode( ) )
        {
            user = SecurityService.getInstance( ).getRegisteredUser( request );
            if ( user == null )
            {
                throw new UserNotSignedException( );
            }
            else
            {
                String strParamError = CommentListenerService.checkComment( comment.getComment( ), strExtendableResourceType,
                        comment.getIdExtendableResource( ), user.getName( ) );
                Object [ ] paramsError = {
                        strParamError
                };

                if ( strParamError != null && StringUtils.isNotEmpty( strParamError ) )
                {
                    SiteMessageService.setMessage( request, MESSAGE_STOP_GENERIC_MESSAGE, paramsError, SiteMessage.TYPE_STOP );
                }

                // Remove the comment only if it does not have subcomments && the delete option is enabled
                // and the user must be the author
                if ( config.getDeleteComments( ) && comment.getEmail( ).equals( user.getEmail( ) )
                        && _commentService.countByIdParent( nIdComment, false ) == 0 )
                {
                    _commentService.remove( nIdComment );
                }
                else
                {
                    SiteMessageService.setMessage( request, CommentConstants.MESSAGE_ERROR_CANNOT_DELETE, SiteMessage.TYPE_ERROR );
                }

                String strFromUrl = request.getParameter( CommentConstants.PARAMETER_FROM_URL );
                if ( CommentConstants.FROM_SESSION.equals( strFromUrl ) )
                {
                    strFromUrl = (String) request.getSession( ).getAttribute( ExtendPlugin.PLUGIN_NAME + CommentConstants.PARAMETER_FROM_URL );
                }
                if ( strFromUrl != null )
                {
                    strFromUrl = strFromUrl.replaceAll( CONSTANT_AND_HTML, CONSTANT_AND );
                }

                sendSafeRedirect( request, strFromUrl );
                return new XPage( );
            }
        }
        redirectToLastUrl( request, CommentConstants.MESSAGE_ERROR_GENERIC_MESSAGE, strIdExtendableResource );
        return null;
    }

    /**
     * Bounds a page index: a value that is not a number gives the first page, a page after the last one gives the last page
     * 
     * @param strPageIndex
     *            the page index
     * @param nItemsCount
     *            the number of items
     * @param nItemsPerPage
     *            the number of items per page
     * @return the page index, from 1 to the number of pages
     */
    public static int boundPageIndex( String strPageIndex, int nItemsCount, int nItemsPerPage )
    {
        int nPageIndex = Math.max( 1, NumberUtils.toInt( strPageIndex, 1 ) );
        int nPagesCount = ( nItemsPerPage > 0 ) ? Math.max( 1, ( nItemsCount + nItemsPerPage - 1 ) / nItemsPerPage ) : 1;
        return Math.min( nPageIndex, nPagesCount );
    }
}
