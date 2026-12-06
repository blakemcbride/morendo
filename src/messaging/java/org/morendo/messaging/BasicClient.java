/*
 * Copyright 2002-2010 Jamocha
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://ruleml-dev.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.messaging;

import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.ObjectMessage;
import jakarta.jms.TextMessage;
import jakarta.jms.Topic;
import jakarta.jms.TopicConnection;
import jakarta.jms.TopicConnectionFactory;
import jakarta.jms.TopicPublisher;
import jakarta.jms.TopicSession;
import jakarta.jms.TopicSubscriber;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.morendo.rete.Rete;

import java.io.Serializable;
import java.util.Properties;

import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;

/**
 * @author Peter Lin
 */
public final class BasicClient implements MessageClient {

    /** */
    private volatile Rete ENGINE = null;

    private Context CTX = null;
    private TopicConnection CONN = null;
    private Topic TOPIC = null;
    private TopicSession SESSION = null;
    private TopicSubscriber SUBSCRIBER = null;
    private TopicPublisher PUBLISHER = null;
    private String URL = null;
    private String JNDI = null;
    private String FACTORYNAME = null;
    private String USER = null;
    private String PASSWORD = null;
    private String TOPICNAME = null;
    private String CLIENTNAME = null;
    private Thread CLIENTTHREAD = null;

    protected Logger log = LogManager.getLogger(BasicClient.class);

    /** */
    public BasicClient() {
        super();
    }

    public BasicClient(
            String url,
            String initctxfactory,
            String factory,
            String topic,
            String user,
            String pwd,
            String name) {
        this.URL = url;
        this.JNDI = initctxfactory;
        this.FACTORYNAME = factory;
        this.USER = user;
        this.TOPICNAME = topic;
        this.PASSWORD = pwd;
        this.CLIENTNAME = name;
        init();
    }

    /**
     * Connects to the topic, whole or not at all.
     *
     * @throws IllegalStateException with the reason when that fails (it was a NullPointerException,
     *     or a client without a session)
     */
    public final void init() {
        Properties prop = new Properties();
        prop.put(Context.INITIAL_CONTEXT_FACTORY, this.JNDI);
        prop.put(Context.PROVIDER_URL, this.URL);
        prop.put(Context.SECURITY_PRINCIPAL, this.USER);
        prop.put(Context.SECURITY_CREDENTIALS, this.PASSWORD);
        try {
            this.CTX = new InitialContext(prop);
            this.openConnection();
            this.SESSION = CONN.createTopicSession(false, TopicSession.AUTO_ACKNOWLEDGE);

            if (this.TOPIC == null) {
                this.TOPIC = this.SESSION.createTopic(this.TOPICNAME);
            }

            this.SUBSCRIBER = this.SESSION.createSubscriber(TOPIC, null, true);
            this.SUBSCRIBER.setMessageListener(this);
            this.PUBLISHER = this.SESSION.createPublisher(TOPIC);
            // no busy wait for the client thread: its run() is empty, so it could end before the
            // loop saw it alive and the loop never ended
            this.startConnection();
        } catch (NamingException | JMSException | RuntimeException e) {
            this.close();
            throw cannotConnect(e);
        }
    }

    private IllegalStateException cannotConnect(Exception e) {
        return new IllegalStateException(
                "message client " + this.CLIENTNAME + " cannot connect to " + this.URL + ": " + e,
                e);
    }

    /**
     * Closes the connection; no message is processed after it. JMS waits for a message being
     * processed, which waits for this thread when it is the message that says (clear) or (exit), so
     * a thread of its own closes, and this one waits for it a few seconds at most.
     */
    public void close() {
        this.ENGINE = null;
        Thread closer =
                Thread.ofPlatform().daemon(true).name("morendo-jms-close").start(this::release);
        try {
            closer.join(CLOSE_WAIT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** How long close() waits, in milliseconds. */
    private static final long CLOSE_WAIT = 3000;

    /**
     * Closes every resource, each on its own, so one failure does not leak the rest. The subscriber
     * is not durable, so there is nothing to unsubscribe (unsubscribe threw, and the connection was
     * never closed).
     */
    private synchronized void release() {
        closeQuietly(this.PUBLISHER == null ? null : this.PUBLISHER::close);
        closeQuietly(this.SUBSCRIBER == null ? null : this.SUBSCRIBER::close);
        closeQuietly(this.SESSION == null ? null : this.SESSION::close);
        closeQuietly(this.CONN == null ? null : this.CONN::stop);
        closeQuietly(this.CONN == null ? null : this.CONN::close);
        closeQuietly(this.CTX == null ? null : this.CTX::close);
        this.SUBSCRIBER = null;
        this.PUBLISHER = null;
        this.CONN = null;
        this.TOPIC = null;
        if (this.CLIENTTHREAD != null) {
            this.CLIENTTHREAD.interrupt();
            this.CLIENTTHREAD = null;
        }
    }

    private interface Closer {
        void close() throws Exception;
    }

    private void closeQuietly(Closer closer) {
        if (closer == null) {
            return;
        }
        try {
            closer.close();
        } catch (Exception e) {
            log.warn(e.toString(), e);
        }
    }

    public void connect() {
        try {
            openConnection();
        } catch (NamingException | JMSException e) {
            throw cannotConnect(e);
        }
    }

    private void openConnection() throws NamingException, JMSException {
        log.info("factoryname: " + this.FACTORYNAME);
        if (!(this.CTX.lookup(this.FACTORYNAME) instanceof TopicConnectionFactory factory)) {
            throw new NamingException(this.FACTORYNAME + " is not a TopicConnectionFactory");
        }
        this.CONN = factory.createTopicConnection();
        log.info("created TopicConnection");
        try {
            this.TOPIC = (Topic) this.CTX.lookup(this.TOPICNAME);
        } catch (NamingException e) {
            // the session creates it
            log.info("no topic " + this.TOPICNAME + " to look up: " + e);
        }
    }

    public String getConnectionFactory() {
        return this.FACTORYNAME;
    }

    public String getInitialContextFactory() {
        return this.JNDI;
    }

    public String getName() {
        return this.CLIENTNAME;
    }

    public String getProviderURL() {
        return this.URL;
    }

    public String getSecurityCredentials() {
        return this.PASSWORD;
    }

    public String getSecurityPrinciple() {
        return this.USER;
    }

    public String getTopic() {
        return this.TOPICNAME;
    }

    public boolean publish(Serializable message) {
        try {
            if (message instanceof String string) {
                // if the message is a string, we create a Text message
                // and publish it.
                TextMessage resp = this.SESSION.createTextMessage(string);
                resp.setJMSType(MessageConstants.TEXT_MSG);
                this.PUBLISHER.publish(resp);
            } else if (message instanceof ObjectMessage objectMessage) {
                (objectMessage).setJMSType(MessageConstants.OBJECT_MSG);
                this.PUBLISHER.publish((Message) message);
            } else {
                Message resp = this.SESSION.createObjectMessage(message);
                resp.setJMSType(MessageConstants.TEXT_MSG);
                this.PUBLISHER.publish(resp);
            }
            return true;
        } catch (JMSException e) {
            log.warn(e.toString(), e);
            return false;
        }
    }

    public void publishObject(Object body) {
        try {
            if (body instanceof ObjectMessage) {
                this.PUBLISHER.publish((Message) body);
            } else {
                ObjectMessage resp = this.SESSION.createObjectMessage();
                resp.setObject((Serializable) body);
                this.PUBLISHER.publish(resp);
            }
        } catch (JMSException e) {
            log.warn(e.toString(), e);
        }
    }

    public void setConnectionFactory(String name) {
        this.FACTORYNAME = name;
    }

    public void setInitialContextFactory(String ctxname) {
        this.JNDI = ctxname;
    }

    public void setName(String name) {
        this.CLIENTNAME = name;
    }

    public void setProviderURL(String url) {
        this.URL = url;
    }

    public void setSecurityCredentials(String pwd) {
        this.PASSWORD = pwd;
    }

    public void setSecurityPrinciple(String username) {
        this.USER = username;
    }

    public void setTopic(String topic) {
        this.TOPICNAME = topic;
    }

    public void setRete(Rete engine) {
        this.ENGINE = engine;
    }

    public void start() {
        try {
            startConnection();
        } catch (JMSException e) {
            log.warn(e.toString(), e);
        }
    }

    private void startConnection() throws JMSException {
        CONN.start();
        this.CLIENTTHREAD = new Thread(this);
        this.CLIENTTHREAD.start();
    }

    public void onMessage(Message msg) {
        // nothing escapes: an exception thrown from onMessage makes the provider deliver the
        // message again, forever
        Rete engine = this.ENGINE;
        try {
            if (engine != null && msg != null && msg.getJMSType() != null) {
                ContentHandler handler = this.getHandler(msg);
                // we expect the message to be an object message and not a
                // simple
                // TextMessage. If it's not an ObjectMessage, we ignore it.
                if (msg instanceof ObjectMessage omsg && handler != null) {
                    handler.processMessage(omsg, engine, this);
                } else if (msg instanceof TextMessage tmsg && handler != null) {
                    handler.processMessage(tmsg, engine, this);
                    log.info(tmsg.getText());
                }
            }
        } catch (JMSException e) {
            log.warn("Communication error: " + e.getMessage(), e);
        } catch (RuntimeException e) {
            log.error("message not processed: " + e, e);
        }
    }

    public void run() {}

    /**
     * Method looks in the Content handler registry to find the appropriate type of handler
     *
     * @param msg
     * @return
     */
    public ContentHandler getHandler(Message msg) {
        try {
            return ContentHandlerRegistry.findHandler(msg.getJMSType());
        } catch (JMSException e) {
            return null;
        }
    }
}
