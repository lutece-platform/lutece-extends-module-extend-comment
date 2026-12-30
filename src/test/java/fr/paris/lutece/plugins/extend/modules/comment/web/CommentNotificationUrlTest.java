/*
 * Copyright (c) 2002-2026, City of Paris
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import fr.paris.lutece.plugins.extend.modules.comment.business.Comment;
import fr.paris.lutece.plugins.extend.modules.comment.business.config.CommentExtenderConfig;
import fr.paris.lutece.plugins.extend.service.extender.IResourceExtenderService;
import fr.paris.lutece.portal.business.mailinglist.MailingList;
import fr.paris.lutece.portal.business.mailinglist.MailingListHome;
import fr.paris.lutece.portal.business.mailinglist.MailingListUsersFilter;
import fr.paris.lutece.portal.service.mail.MailItem;
import fr.paris.lutece.portal.service.mail.MailService;
import fr.paris.lutece.portal.service.mailinglist.AdminMailingListService;
import fr.paris.lutece.portal.service.workgroup.AdminWorkgroupService;
import fr.paris.lutece.test.LuteceTestCase;
import fr.paris.lutece.test.mocks.MockHttpServletRequest;
import fr.paris.lutece.test.mocks.mail.MockMailbox;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;

/**
 * The link in the notification of a comment
 */
public class CommentNotificationUrlTest extends LuteceTestCase
{
    private static final String PROPERTY_ALLOWED_HOSTS = "lutece.security.allowedHosts";
    private static final String PROPERTY_PROD_URL = "lutece.prod.url";
    private static final String PROD_URL = "https://prod.example.test/site";
    private static final String LISTED_HOST = "www.example.test";
    private static final String OTHER_HOST = "other.example.test";
    private static final String LINK = "href=";

    private MailingList _mailingList;

    @BeforeEach
    public void createMailingList( )
    {
        clearUrls( );
        _mailingList = new MailingList( );
        _mailingList.setName( "comment notification test" );
        _mailingList.setDescription( "comment notification test" );
        _mailingList.setWorkgroup( AdminWorkgroupService.ALL_GROUPS );
        MailingListHome.create( _mailingList );

        MailingListUsersFilter filter = new MailingListUsersFilter( );
        filter.setWorkgroup( AdminWorkgroupService.ALL_GROUPS );
        filter.setRole( AdminMailingListService.ALL_ROLES );
        MailingListHome.addFilterToMailingList( filter, _mailingList.getId( ) );
    }

    @AfterEach
    public void removeMailingList( )
    {
        clearUrls( );
        MailingListHome.remove( _mailingList.getId( ) );
    }

    /**
     * The url of the configuration, or the one of a listed host
     */
    @Test
    public void testLinkWithTheUrlOfTheSite( ) throws Exception
    {
        System.setProperty( PROPERTY_PROD_URL, PROD_URL );
        System.setProperty( PROPERTY_ALLOWED_HOSTS, LISTED_HOST );
        // the request of a listed host first, then the configuration
        String strMail = notify( LISTED_HOST );
        assertTrue( strMail.contains( "http://" + LISTED_HOST ), strMail );

        strMail = notify( OTHER_HOST );
        assertTrue( strMail.contains( PROD_URL + "/jsp/site/Portal.jsp?page=" ), strMail );
        assertFalse( strMail.contains( OTHER_HOST ), strMail );
    }

    /**
     * The url of the site is not known: the notification is sent, without link
     */
    @Test
    public void testNotificationWithoutTheUrlOfTheSite( ) throws Exception
    {
        for ( String strAllowedHosts : new String [ ] {
                "", LISTED_HOST
        } )
        {
            System.setProperty( PROPERTY_ALLOWED_HOSTS, strAllowedHosts );
            String strMail = notify( OTHER_HOST );
            assertFalse( strMail.contains( OTHER_HOST ), strMail );
            assertFalse( strMail.contains( LINK ), strMail );
        }
    }

    private String notify( String strHost ) throws Exception
    {
        String strMarker = "resource-" + System.nanoTime( );
        IResourceExtenderService service = (IResourceExtenderService) Proxy.newProxyInstance( getClass( ).getClassLoader( ), new Class<?> [ ] {
                IResourceExtenderService.class
        }, ( proxy, method, args ) -> "getExtendableResourceName".equals( method.getName( ) ) ? strMarker : null );
        CommentApp app = new CommentApp( );
        Field field = CommentApp.class.getDeclaredField( "_resourceExtenderService" );
        field.setAccessible( true );
        field.set( app, service );

        Comment comment = new Comment( );
        comment.setIdExtendableResource( "42" );
        comment.setExtendableResourceType( "PAGE" );
        comment.setName( "Visitor" );
        comment.setEmail( "visitor@example.org" );
        comment.setComment( "A comment" );

        CommentExtenderConfig config = new CommentExtenderConfig( );
        config.setIdMailingList( _mailingList.getId( ) );

        MockHttpServletRequest request = new MockHttpServletRequest( );
        request.setServerName( strHost );
        request.addHeader( "Host", strHost );

        Method method = CommentApp.class.getDeclaredMethod( "sendCommentNotification", jakarta.servlet.http.HttpServletRequest.class, Comment.class,
                CommentExtenderConfig.class );
        method.setAccessible( true );
        method.invoke( app, request, comment, config );

        return readMail( strMarker );
    }

    /**
     * The mail of the test. The mail daemon, signaled when a mail is queued, may already have sent it to the test mailbox: both the queue and the
     * mailbox are read
     */
    private String readMail( String strMarker ) throws MessagingException, IOException, InterruptedException
    {
        long lEnd = System.nanoTime( ) + TimeUnit.SECONDS.toNanos( 30 );

        while ( System.nanoTime( ) < lEnd )
        {
            while ( MailService.getQueue( ).size( ) > 0 )
            {
                MailItem item = MailService.getQueue( ).consume( );

                if ( ( item != null ) && item.getMessage( ).contains( strMarker ) )
                {
                    return item.getMessage( );
                }
            }

            for ( MimeMessage message : MockMailbox.getMessages( ) )
            {
                String strText = getText( message );

                if ( strText.contains( strMarker ) )
                {
                    return strText;
                }
            }

            TimeUnit.MILLISECONDS.sleep( 100 );
        }

        return fail( "no mail" );
    }

    private static String getText( Part part ) throws MessagingException, IOException
    {
        Object content = part.getContent( );

        if ( content instanceof Multipart )
        {
            StringBuilder sb = new StringBuilder( );
            for ( int i = 0; i < ( (Multipart) content ).getCount( ); i++ )
            {
                sb.append( getText( ( (Multipart) content ).getBodyPart( i ) ) );
            }
            return sb.toString( );
        }

        return ( content instanceof InputStream ) ? new String( ( (InputStream) content ).readAllBytes( ), StandardCharsets.UTF_8 ) : String.valueOf( content );
    }

    private static void clearUrls( )
    {
        System.clearProperty( PROPERTY_ALLOWED_HOSTS );
        System.clearProperty( PROPERTY_PROD_URL );
    }
}
