
# Funcionamiento Socket's

## LOS SOCKETS EN JAVA

A. Fundamentos

Los sockets son un sistema de comunicación entre procesos de diferentes máquinas de una red. Más exactamente, un socket es un punto de comunicación por el cual un proceso puede emitir o recibir información.

Fueron popularizados por Berckley Software Distribution, de la universidad norteamericana de Berkley. Los sockets han de ser capaces de utilizar el protocolo de streams TCP (Transfer Contro Protocol) y el de datagramas UDP (User Datagram Protocol).

Utilizan una serie de primitivas para establecer el punto de comunicación, para conectarse a una máquina remota en un determinado puerto que esté disponible, para escuchar en él, para leer o escribir y publicar información en él, y finalmente para desconectarse.

Con todas primitivas se puede crear un sistema de diálogo muy completo.



Imagen 10: Funcionamiento de una conexión socket

Para más información véase [Rifflet, 1998].



B. Ejemplo de uso

Para comprender el funcionamiento de los sockets no hay nada mejor que estudiar un ejemplo. El que a continuación se presenta establece un pequeño diálogo entre un programa servidor y sus clientes, que intercambiarán cadenas de información.

---

a.) Programa Cliente

El programa cliente se conecta a un servidor indicando el nombre de la máquina y el número puerto (tipo de servicio que solicita) en el que el servidor está instalado.

Una vez conectado, lee una cadena del servidor y la escribe en la pantalla:

```java


import java.net.*;

import java.io.*;



public class Cliente {

    static final String HOST = "localhost";

    static final int PUERTO=5000;

    public Cliente( )

    {

        try{

           Socket skCliente = new Socket( HOST , PUERTO );

           BufferedReader entrada = new BufferedReader(new InputStreamReader(skCliente.getInputStream()));

           System.out.println( “ C : Conectado a <”+HOST+”>” );

           System.out.println( “ S: ”+entrada.readLine() );

           skCliente.close();

           System.out.println( “ C : Desconectado del <”+HOST+”>” );

      } catch( Exception e ){

          System.out.println( “ C : ”+e.getMessage() );

      }

    }

    public static void main(String[] args) {

         // TODO Auto-generated method stub

         Cliente c=new Cliente();

    }

}

```

Salida en Consola:

 C : Conectado a <localhost>

  S: Hola cliente #0

 C : Desconectado del <localhost>



En primer lugar se crea el socket denominado skCliente, al que se le especifican el nombre de host (HOST) y el número de puerto (PORT) en este ejemplo constantes.

Luego se asocia el flujo de datos de dicho socket (obtenido mediante getInputStream)), que es asociado a un flujo (flujo) DataInputStream de lectura secuencial. De dicho flujo capturamos una cadena ( readUTF() ), y la imprimimos por pantalla (System.out).

El socket se cierra, una vez finalizadas las operaciones, mediante el método close().

Debe observarse que se realiza una gestión de excepción para capturar los posibles fallos tanto de los flujos de datos como del socket.

---

b.) Programa Servidor

El programa servidor se instala en un puerto determinado, a la espera de conexiones, a las que tratará mediante un segundo socket.

Cada vez que se presenta un cliente, le saluda con una frase "Hola cliente N".

Este servidor sólo atenderá hasta tres clientes, y después finalizará su ejecución, pero es habitual utilizar bucles infinitos ( while(true) ) en los servidores, para que atiendan llamadas continuamente.

Tras atender cuatro clientes, el servidor deja de ofrecer su servicio:
```java


import java.io.*;

import java.net.*;



public class Servidor {

    static final int PUERTO=5000;

    public Servidor( )

   {

      try{

          ServerSocket skServidor = new ServerSocket( PUERTO );

          System.out.println(" S : Escucho el puerto " + PUERTO );

          for ( int numCli = 0; numCli < 3; numCli++ )

          {

              Socket skCliente = skServidor.accept(); //Crea objeto

              System.out.println(" S : Sirvo al cliente " + numCli);

              DataOutputStream salida = new DataOutputStream (skCliente.getOutputStream());

              salida.writeBytes( "Hola cliente " + numCli );

              skCliente.close();

          } 

         System.out.println(" S : Demasiados clientes por hoy");

      } catch( Exception e ){

          System.out.println( e.getMessage() );

      }

   }



    public static void main(String[] args) {

        // TODO Auto-generated method stub

        Servidor s=new Servidor();

     }

}


```

Utiliza un objeto de la clase ServerSocket (skServidor), que sirve para esperar las conexiones en un puerto determinado (PUERTO), y un objeto de la clase Socket (skCliente) que sirve para gestionar una conexión con cada cliente.

Mediante un bucle for y la variable numCli se restringe el número de clientes a tres, con lo que cada vez que en el puerto de este servidor aparezca un cliente, se atiende y se incrementa el contador.

Para atender a los clientes se utiliza la primitiva accept() de la clase ServerSocket, que es una rutina que crea un nuevo Socket (skCliente) para atender a un cliente que se ha conectado a ese servidor.

Se asocia al socket creado (skCliente) un flujo (flujo) de salida DataOutputStream de escritura secuencial, en el que se escribe el mensaje a enviar al cliente.

El tratamiento de las excepciones es muy reducido en nuestro ejemplo, tan solo se captura e imprime el mensaje que incluye la excepción mediante getMessage().

--- 

c.) Ejecución

Aunque la ejecución de los sockets está diseñada para trabajar con ordenadores en red, en sistemas operativos multitarea (por ejemplo Windows y UNIX) se puede probar el correcto funcionamiento de un programa de sockets en una misma máquina.

Para ellos se ha de colocar el servidor en una ventana, obteniendo lo siguiente:

>java Servidor

S : Escucho el puerto 5000



En otra ventana se lanza varias veces el programa cliente, obteniendo:

>java Cliente

C : Conectado a <localhost>

S: Hola cliente #0

C : Desconectado del <localhost>



>java cliente

C : Conectado a <localhost>

S: Hola cliente #1

C : Desconectado del <localhost>



>java cliente

C : Conectado a <localhost>

S: Hola cliente #2

C : Desconectado del <localhost>



>java cliente

C: connection refused: no further information

--- 


Mientras tanto en la ventana del servidor se ha impreso:

S : Sirvo al cliente 1

S : Sirvo al cliente 2

S : Sirvo al cliente 3

S : Demasiados clientes por hoy



Cuando se lanza el cuarto de cliente, el servidor ya ha cortado la conexión, con lo que se lanza una excepción.

Obsérvese que tanto el cliente como el servidor pueden leer o escribir del socket. Los mecanismos de comunicación pueden ser refinados cambiando la implementación de los sockets, mediante la utilización de las clases abstractas que el paquete java.net provee.

---

## Socket Cliente SMTP - Ejemplo conexion mail.ficct.uagrm.edu.bo

Con el conocimiento obtenido en ejercios anteriores se pide realizar un programa que me permita conectar al Correo Electrónico de la FICCT, con la cuentas entregadas en Clases se pide realizar un programa para el Envio de un Correo Electrónico, para ello deber considerar que hay la siguiente información :

Servidor :  mail.ficct.uagrm.edu.bo

user_emisor : juan.perez@gmail.com

user_receptor : grupo0XsY@ficct.uagrm.edu.bo    donde X:01..12 es el numero de grupo, Y:SA..SC es la Materia Grupo Inscrita

para poder RECIBIR la información del servidor usara una memoria intermedia con socket.getInputStream()

para poder ENVIAR la información del servidor usara una memoria intermedia con socket.getOutputStream()

con esta informacion se construye un programa que envia un correo, este ejemplo debera ser la base para el desarrollo del 1er Proyecto EMAIL, se ruega realizar un analisis para su posterior uso.



```java

import java.io.*;

import java.net.*;



public class ClienteSMTP {



    public static void main(String[] args) {

        // TODO Auto-generated method stub

        String servidor="mail.ficct.uagrm.edu.bo";

        //String servidor="172.20.172.254";

        String user_receptor="grupo01sa@ficct.uagrm.edu.bo";

        String user_emisor="evansbv@gmail.com";

        String line;

        String comando="";

        int puerto=25;

       

        try{

            //se establece conexion abriendo un socket especificando el servidor y puerto SMTP

            Socket socket=new Socket(servidor,puerto);

            BufferedReader entrada = new BufferedReader(new InputStreamReader(socket.getInputStream()));

            DataOutputStream salida = new DataOutputStream (socket.getOutputStream());

            // Escribimos datos en el canal de salida establecido con el puerto del protocolo SMTP del servidor

            if( socket != null && entrada != null && salida != null )

            {

                System.out.println("S : "+entrada.readLine());

       

                comando="EHLO "+servidor+" \r\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );   

                System.out.println("S : "+getMultiline(entrada));

               

                comando="MAIL FROM : "+user_emisor+" \r\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+entrada.readLine());               



                comando="RCPT TO : "+user_receptor+" \r\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+entrada.readLine());

               

                comando="DATA\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+getMultiline(entrada));

               

                comando="Subject:DEMO X\r\n"+"Probando\n"+"el envio de mensajes\n"+".\r\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+entrada.readLine());

               

                comando="QUIT\r\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+entrada.readLine());

            }

            // Cerramos los flujos de salida y de entrada y el socket cliente

            salida.close();

            entrada.close();

            socket.close();

        }catch(UnknownHostException e){

            e.printStackTrace();

            System.out.println(" S : No se pudo conectar con el servidor indicado");

        }catch (IOException e){

            e.printStackTrace();

        }

    }

//Permite Leer multiples lineas del Protocolo SMTP

   static protected String getMultiline(BufferedReader in) throws IOException{

        String lines = "";

        while (true){

            String line = in.readLine();

            if (line == null){

               // Server closed connection

               throw new IOException(" S : Server unawares closed the connection.");

            }

            if (line.charAt(3)==' '){

                lines=lines+"\n"+line;

                // No more lines in the server response

                break;

            }           

            // Add read line to the list of lines

            lines=lines+"\n"+line;

        }       

        return lines;

    }

}

```

---

## Socket Cliente POP- Ejemplo conexion mail.ficct.uagrm.edu.bo

Con el conocimiento obtenido en ejercicios anteriores se pide realizar un programa que me permita conectar al Correo Electrónico de la FICCT, con la cuentas entregadas en Clases se pido realizar un programa para la Recepcion de un Correo Electrónico, para ello deber considerar que hay la siguiente información:

Servidor :  mail.ficct.uagrm.edu.bo

user_emisor : juan.perez@gmail.com

user_receptor : grupo0XsY@ficct.uagrm.edu.bo    donde X:01..12 es el numero de grupo, Y:SA..SC es la Materia Grupo Inscrita

para poder RECIBIR la información del servidor usara una memoria intermedia con socket.getInputStream()

para poder ENVIAR la información del servidor usara una memoria intermedia con socket.getOutputStream()

con esta información se construye un programa que envia un correo, este ejemplo deberá ser la base para el desarrollo del 1er Proyecto EMAIL, se ruega realizar un análisis para su posterior uso.


```java

import java.io.*;

import java.net.*;



public class ClientePOP {

    public static void main(String[] args) {

        //se establecen las cadenas con informacion del servidor,usuario receptor y emisor del email y puerto de conexion

        String servidor="mail.ficct.uagrm.edu.bo";

        //String servidor="172.20.172.254";

        String usuario="grupo01sa";

        String contrasena="grupo0101";

        String comando="";

        String linea="";

        int puerto=110;

   

        try{

            //se establece conexion abriendo un socket especificando el servidor y puerto SMTP

            Socket socket=new Socket(servidor,puerto);

            BufferedReader entrada = new BufferedReader(new InputStreamReader(socket.getInputStream()));

            DataOutputStream salida = new DataOutputStream (socket.getOutputStream());

            // Escribimos datos en el canal de salida establecido con el puerto del protocolo SMTP del servidor

            if( socket != null && entrada != null && salida != null ){

                System.out.println("S : "+entrada.readLine()+"\r\n");

       

                comando="USER "+usuario+"\r\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+entrada.readLine()+"\r\n");

               

                comando="PASS "+contrasena+"\r\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+entrada.readLine()+"\r\n");

               

                comando="LIST \r\n";

                System.out.print("C : "+comando);   

                salida.writeBytes( comando );                           

                System.out.println("S : "+getMultiline(entrada)+"\r\n");               

               

                comando="RETR 5\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+getMultiline(entrada)+"\r\n");   

               

                comando="QUIT\r\n";

                System.out.print("C : "+comando);

                salida.writeBytes( comando );               

                System.out.println("S : "+entrada.readLine()+"\r\n");

            }

            // Cerramos los flujos de salida y de entrada y el socket cliente

            salida.close();

            entrada.close();

            socket.close();

        }catch(UnknownHostException e){

            e.printStackTrace();

            System.out.println(" S : no se pudo conectar con el servidor indicado");

        }catch (IOException e){

            e.printStackTrace();

        }

    }

// Permite leer multiples lineas de respuesta del Protocolo POP

    static protected String getMultiline(BufferedReader in) throws IOException{

        String lines = "";

        while (true){

            String line = in.readLine();

            if (line == null){

               // Server closed connection

               throw new IOException(" S : Server unawares closed the connection.");

            }

            if (line.equals(".")){

                // No more lines in the server response

                break;

            }

            if ((line.length() > 0) && (line.charAt(0) == '.')){

                // The line starts with a "." - strip it off.

                line = line.substring(1);

            }

            // Add read line to the list of lines

            lines=lines+"\n"+line;

        }       

        return lines;

    }

}

```

