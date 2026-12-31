CarDeck - first setup on the car (Windows)
(Português abaixo)

What it does
  Finds adb (or gets Google's Platform Tools with winget), waits for the car, copies the
  latest CarDeck APK to the car's Download folder if the app is not there yet, and gives the
  permissions that are missing. It does not update an app that is already there: CarDeck
  offers its updates by itself. It can be run again at any time.

How to use
  1. Unzip this folder on a Windows PC with internet.
  2. Park the car and turn on ADB in its engineering menu, which asks for a password:
     https://jconfig.app/tutorial?lang=en
  3. Connect the PC with a data cable to the car's USB port that carries data, not one that
     only charges. If the car is not found, try the other port.
  4. Double-click First-Install.cmd. When there is something for you to do, a yellow box
     says what: allow USB debugging on the car, install the APK from the car's Download
     folder with a file manager and open CarDeck once, then press Enter on the PC.

The last lines say what is done and what is not.
Options, from a terminal: First-Install.cmd -Serial <adb serial> -TimeoutMinutes 20 -Lang en|pt-BR
Help, and every command: https://carlosrpg.github.io/CarDeck/


CarDeck - primeira configuração no carro (Windows)

O que faz
  Encontra o adb (ou obtém o Platform Tools do Google com o winget), espera o carro, copia o
  APK mais recente do CarDeck para a pasta Download do carro se o app ainda não estiver lá, e
  dá as permissões que faltam. Ele não atualiza um app que já está no carro: o próprio
  CarDeck oferece as atualizações. Pode ser usado de novo quando quiser.

Como usar
  1. Descompacte esta pasta em um PC com Windows e internet.
  2. Estacione e ligue o ADB no menu de engenharia do carro, que pede uma senha:
     https://jconfig.app/tutorial
  3. Ligue o PC com um cabo de dados à porta USB do carro que passa dados, não uma que só
     carrega. Se o carro não for encontrado, tente a outra porta.
  4. Dê dois cliques em First-Install.cmd. Quando você precisar fazer algo, uma caixa amarela
     diz o quê: permitir a depuração USB no carro, instalar o APK da pasta Download do carro
     com um gerenciador de arquivos e abrir o CarDeck uma vez, e depois apertar Enter no PC.

As últimas linhas dizem o que está pronto e o que não está.
Opções, pelo terminal: First-Install.cmd -Serial <serial do adb> -TimeoutMinutes 20 -Lang en|pt-BR
Ajuda e todos os comandos: https://carlosrpg.github.io/CarDeck/pt/
